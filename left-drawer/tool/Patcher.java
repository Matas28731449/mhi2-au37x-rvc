import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Handle;
import jdk.internal.org.objectweb.asm.Label;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;

/**
 * Build tool for the left-drawer patch. Uses the ASM copy bundled with the JDK
 * (run with --add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED).
 *
 *   Patcher dfm       stock DrawerFocusManager.class       out.class
 *   Patcher popup     stock PopupDrawerController.class    out.class
 *   Patcher renderer  stock PopupDrawerRendererHigh.class  out.class
 *   Patcher downgrade javac output .class                  out.class
 *
 * Stock methods are not edited. A method that needs new behaviour is renamed
 * to name$stock and a small wrapper with the original name is added, so all
 * existing call sites reach the wrapper. Every wrapper falls back to the stock
 * result if the helper throws anything at all.
 */
public final class Patcher implements Opcodes {

    static final String HELPER = "rvcmod/leftdrawer/LeftDrawer";
    static final String DFM = "de/esolutions/hmi/widgets/audi/evo/DrawerFocusManager";
    static final String POPUP = "de/esolutions/hmi/widgets/audi/evo/widgets/PopupDrawerController";
    static final String POPUP_SUPER = "de/esolutions/hmi/widgets/audi/evo/widgets/ContainerController";
    static final String RENDERER = "de/esolutions/hmi/widgets/audi/evo/high/widgets/PopupDrawerRendererHigh";
    static final String CONTROLLER_DESC = "Lde/esolutions/hmi/widgets/audi/base/widgets/AbstractWidgetController;";
    static final String APPLY_DESC = "(Lde/esolutions/hmi/widgets/audi/evo/high/RedrawContextHigh;)V";
    static final String TERMINAL_DESC = "Lde/esolutions/hmi/widgets/audi/base/HMITerminalImpl;";
    static final String SET_SCREEN_DESC = "(Lde/audi/atip/hmi/view/IScreenData;Lde/audi/atip/hmi/view/Screen;)V";
    static final String SUFFIX = "$stock";
    static final int CLASS_VERSION = 46;

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException("usage: Patcher dfm|popup|renderer|downgrade in.class out.class");
        }
        byte[] in = Files.readAllBytes(new File(args[1]).toPath());
        byte[] out;
        if ("dfm".equals(args[0])) {
            out = patchDfm(in);
        } else if ("popup".equals(args[0])) {
            out = patchPopup(in);
        } else if ("renderer".equals(args[0])) {
            out = patchRenderer(in);
        } else if ("downgrade".equals(args[0])) {
            out = downgrade(in);
        } else {
            throw new IllegalArgumentException(args[0]);
        }
        File target = new File(args[2]);
        target.getParentFile().mkdirs();
        try (FileOutputStream stream = new FileOutputStream(target)) {
            stream.write(out);
        }
        System.out.println(args[0] + ": " + in.length + " -> " + out.length + " bytes  " + target);
    }

    /** Renames the listed methods to name$stock (private) and checks all were found. */
    static class Renamer extends ClassVisitor {
        final String expectedName;
        final Map<String, Boolean> renames = new HashMap<>();
        final Set<String> drops = new HashSet<>();
        final Set<String> seen = new HashSet<>();
        final Set<String> fields = new HashSet<>();
        final Set<String> requiredFields = new HashSet<>();
        final Set<String> absent = new HashSet<>();
        String expectedSuper;

        Renamer(ClassVisitor next, String expectedName) {
            super(ASM8, next);
            this.expectedName = expectedName;
        }

        void rename(String name, String desc) {
            renames.put(name + desc, Boolean.TRUE);
        }

        void drop(String name, String desc) {
            drops.add(name + desc);
        }

        /** A method the patch is going to add; the stock class must not have it. */
        void requireAbsent(String name, String desc) {
            absent.add(name + desc);
        }

        void requireSuper(String name) {
            expectedSuper = name;
        }

        void requireField(String name, String desc) {
            requiredFields.add(name + ":" + desc);
        }

        @Override
        public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
            if (!expectedName.equals(name)) {
                throw new IllegalStateException("unexpected class " + name);
            }
            if (version != CLASS_VERSION) {
                throw new IllegalStateException("unexpected class version " + version);
            }
            if (expectedSuper != null && !expectedSuper.equals(superName)) {
                throw new IllegalStateException("unexpected superclass " + superName);
            }
            super.visit(version, access, name, signature, superName, interfaces);
        }

        @Override
        public jdk.internal.org.objectweb.asm.FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
            fields.add(name + ":" + desc);
            return super.visitField(access, name, desc, signature, value);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            String key = name + desc;
            if (name.endsWith(SUFFIX)) {
                throw new IllegalStateException("class looks already patched: " + key);
            }
            if (absent.contains(key)) {
                throw new IllegalStateException("stock class already has " + key);
            }
            if (drops.contains(key)) {
                seen.add(key);
                return null;
            }
            if (renames.containsKey(key)) {
                seen.add(key);
                if ((access & (ACC_STATIC | ACC_ABSTRACT | ACC_NATIVE)) != 0) {
                    throw new IllegalStateException("cannot wrap " + key);
                }
                int priv = (access & ~(ACC_PUBLIC | ACC_PROTECTED)) | ACC_PRIVATE;
                return super.visitMethod(priv, name + SUFFIX, desc, signature, exceptions);
            }
            return super.visitMethod(access, name, desc, signature, exceptions);
        }

        void check() {
            for (String key : renames.keySet()) {
                if (!seen.contains(key)) {
                    throw new IllegalStateException("method not found: " + key);
                }
            }
            for (String key : drops) {
                if (!seen.contains(key)) {
                    throw new IllegalStateException("method not found: " + key);
                }
            }
            for (String field : requiredFields) {
                if (!fields.contains(field)) {
                    throw new IllegalStateException("field not found: " + field);
                }
            }
        }
    }

    // ---------------------------------------------------------------- DrawerFocusManager

    static byte[] patchDfm(byte[] in) {
        ClassReader reader = new ClassReader(in);
        ClassWriter writer = new ClassWriter(reader, 0);
        Renamer renamer = new Renamer(writer, DFM) {
            @Override
            public void visitEnd() {
                check();
                keyWrapper(cv, "isKeyCodeForOptionDrawer", 0);
                keyWrapper(cv, "isKeyCodeForSelectionDrawer", 1);
                keyWrapper(cv, "isOptionDrawerDirection", 2);
                keyWrapper(cv, "isSelectionDrawerDirection", 3);
                setScreenWrapper(cv);
                super.visitEnd();
            }
        };
        renamer.rename("isKeyCodeForOptionDrawer", "(I)Z");
        renamer.rename("isKeyCodeForSelectionDrawer", "(I)Z");
        renamer.rename("isOptionDrawerDirection", "(I)Z");
        renamer.rename("isSelectionDrawerDirection", "(I)Z");
        renamer.rename("setScreen", SET_SCREEN_DESC);
        renamer.requireField("terminal", TERMINAL_DESC);
        renamer.requireField("state", "I");
        reader.accept(renamer, 0);
        return writer.toByteArray();
    }

    /**
     * private boolean NAME(int code) {
     *     boolean stock = this.NAME$stock(code);
     *     try { return LeftDrawer.key(this, WHAT, code, this.state, stock); }
     *     catch (Throwable t) { return stock; }
     * }
     */
    static void keyWrapper(ClassVisitor cv, String name, int what) {
        MethodVisitor mv = cv.visitMethod(ACC_PRIVATE, name, "(I)Z", null, null);
        Label start = new Label();
        Label end = new Label();
        Label handler = new Label();
        mv.visitCode();
        mv.visitTryCatchBlock(start, end, handler, "java/lang/Throwable");
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ILOAD, 1);
        mv.visitMethodInsn(INVOKESPECIAL, DFM, name + SUFFIX, "(I)Z", false);
        mv.visitVarInsn(ISTORE, 2);
        mv.visitLabel(start);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitIntInsn(BIPUSH, what);
        mv.visitVarInsn(ILOAD, 1);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, DFM, "state", "I");
        mv.visitVarInsn(ILOAD, 2);
        mv.visitMethodInsn(INVOKESTATIC, HELPER, "key", "(Ljava/lang/Object;IIIZ)Z", false);
        mv.visitInsn(IRETURN);
        mv.visitLabel(end);
        mv.visitLabel(handler);
        mv.visitInsn(POP);
        mv.visitVarInsn(ILOAD, 2);
        mv.visitInsn(IRETURN);
        mv.visitMaxs(5, 3);
        mv.visitEnd();
    }

    /**
     * public void setScreen(IScreenData data, Screen screen) {
     *     try { LeftDrawer.onScreen(this, this.terminal, screen); } catch (Throwable t) { }
     *     this.setScreen$stock(data, screen);
     * }
     */
    static void setScreenWrapper(ClassVisitor cv) {
        MethodVisitor mv = cv.visitMethod(ACC_PUBLIC, "setScreen", SET_SCREEN_DESC, null, null);
        Label start = new Label();
        Label end = new Label();
        Label handler = new Label();
        Label call = new Label();
        mv.visitCode();
        mv.visitTryCatchBlock(start, end, handler, "java/lang/Throwable");
        mv.visitLabel(start);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, DFM, "terminal", TERMINAL_DESC);
        mv.visitVarInsn(ALOAD, 2);
        mv.visitMethodInsn(INVOKESTATIC, HELPER, "onScreen", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V", false);
        mv.visitLabel(end);
        mv.visitJumpInsn(GOTO, call);
        mv.visitLabel(handler);
        mv.visitInsn(POP);
        mv.visitLabel(call);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ALOAD, 1);
        mv.visitVarInsn(ALOAD, 2);
        mv.visitMethodInsn(INVOKESPECIAL, DFM, "setScreen" + SUFFIX, SET_SCREEN_DESC, false);
        mv.visitInsn(RETURN);
        mv.visitMaxs(3, 3);
        mv.visitEnd();
    }

    // ---------------------------------------------------------------- PopupDrawerController

    static byte[] patchPopup(byte[] in) {
        ClassReader reader = new ClassReader(in);
        ClassWriter writer = new ClassWriter(reader, 0);
        Renamer renamer = new Renamer(writer, POPUP) {
            @Override
            public void visitEnd() {
                check();
                popupKeyWrapper(cv, "isOptionDrawerKey", 0, true);
                popupKeyWrapper(cv, "isSelectionDrawerKey", 1, true);
                popupKeyWrapper(cv, "isOptionDrawerDirection", 2, false);
                popupKeyWrapper(cv, "isSelectionDrawerDirection", 3, false);
                lifetimeWrapper(cv, "initializeWidget", "popupCreated", true);
                lifetimeWrapper(cv, "destroyWidget", "popupDestroyed", false);
                super.visitEnd();
            }
        };
        renamer.requireSuper(POPUP_SUPER);
        renamer.rename("isOptionDrawerKey", "(I)Z");
        renamer.rename("isSelectionDrawerKey", "(I)Z");
        renamer.rename("initializeWidget", "()V");
        renamer.rename("destroyWidget", "()V");
        // inherited from AbstractWidget (public); overridden here for this class only
        renamer.requireAbsent("isOptionDrawerDirection", "(I)Z");
        renamer.requireAbsent("isSelectionDrawerDirection", "(I)Z");
        reader.accept(renamer, 0);
        return writer.toByteArray();
    }

    /**
     * own == true (the stock method is this class's private one, renamed):
     *   private boolean NAME(int code) {
     *       boolean stock = this.NAME$stock(code);
     *       try { return LeftDrawer.popupKey(this, WHAT, code, stock); }
     *       catch (Throwable t) { return stock; }
     *   }
     * own == false (the stock method is the inherited public one):
     *   public boolean NAME(int code) {
     *       boolean stock = super.NAME(code);
     *       ... the same ...
     *   }
     */
    static void popupKeyWrapper(ClassVisitor cv, String name, int what, boolean own) {
        MethodVisitor mv = cv.visitMethod(own ? ACC_PRIVATE : ACC_PUBLIC, name, "(I)Z", null, null);
        Label start = new Label();
        Label end = new Label();
        Label handler = new Label();
        mv.visitCode();
        mv.visitTryCatchBlock(start, end, handler, "java/lang/Throwable");
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ILOAD, 1);
        if (own) {
            mv.visitMethodInsn(INVOKESPECIAL, POPUP, name + SUFFIX, "(I)Z", false);
        } else {
            mv.visitMethodInsn(INVOKESPECIAL, POPUP_SUPER, name, "(I)Z", false);
        }
        mv.visitVarInsn(ISTORE, 2);
        mv.visitLabel(start);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitIntInsn(BIPUSH, what);
        mv.visitVarInsn(ILOAD, 1);
        mv.visitVarInsn(ILOAD, 2);
        mv.visitMethodInsn(INVOKESTATIC, HELPER, "popupKey", "(Ljava/lang/Object;IIZ)Z", false);
        mv.visitInsn(IRETURN);
        mv.visitLabel(end);
        mv.visitLabel(handler);
        mv.visitInsn(POP);
        mv.visitVarInsn(ILOAD, 2);
        mv.visitInsn(IRETURN);
        mv.visitMaxs(4, 3);
        mv.visitEnd();
    }

    /**
     * after == true:
     *   protected void NAME() {
     *       this.NAME$stock();
     *       try { LeftDrawer.HOOK(this); } catch (Throwable t) { }
     *   }
     * after == false: the hook runs first, then the stock method.
     */
    static void lifetimeWrapper(ClassVisitor cv, String name, String hook, boolean after) {
        MethodVisitor mv = cv.visitMethod(ACC_PROTECTED, name, "()V", null, null);
        Label start = new Label();
        Label end = new Label();
        Label handler = new Label();
        Label done = new Label();
        mv.visitCode();
        mv.visitTryCatchBlock(start, end, handler, "java/lang/Throwable");
        if (after) {
            mv.visitVarInsn(ALOAD, 0);
            mv.visitMethodInsn(INVOKESPECIAL, POPUP, name + SUFFIX, "()V", false);
        }
        mv.visitLabel(start);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitMethodInsn(INVOKESTATIC, HELPER, hook, "(Ljava/lang/Object;)V", false);
        mv.visitLabel(end);
        mv.visitJumpInsn(GOTO, done);
        mv.visitLabel(handler);
        mv.visitInsn(POP);
        mv.visitLabel(done);
        if (!after) {
            mv.visitVarInsn(ALOAD, 0);
            mv.visitMethodInsn(INVOKESPECIAL, POPUP, name + SUFFIX, "()V", false);
        }
        mv.visitInsn(RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
    }

    // ---------------------------------------------------------------- PopupDrawerRendererHigh

    static byte[] patchRenderer(byte[] in) {
        ClassReader reader = new ClassReader(in);
        ClassWriter writer = new ClassWriter(reader, 0);
        Renamer renamer = new Renamer(writer, RENDERER) {
            @Override
            public void visitEnd() {
                check();
                applyPropertiesWrapper(cv);
                super.visitEnd();
            }
        };
        renamer.rename("applyProperties", APPLY_DESC);
        reader.accept(renamer, 0);
        return writer.toByteArray();
    }

    /**
     * protected void applyProperties(RedrawContextHigh context) {
     *     this.applyProperties$stock(context);
     *     try { LeftDrawer.placeDrawer(this, this.controller); } catch (Throwable t) { }
     * }
     * "controller" is the protected field inherited from CompositeRendererHigh;
     * the stock method reads it through this class's name in the same way.
     */
    static void applyPropertiesWrapper(ClassVisitor cv) {
        MethodVisitor mv = cv.visitMethod(ACC_PROTECTED, "applyProperties", APPLY_DESC, null, null);
        Label start = new Label();
        Label end = new Label();
        Label handler = new Label();
        Label done = new Label();
        mv.visitCode();
        mv.visitTryCatchBlock(start, end, handler, "java/lang/Throwable");
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ALOAD, 1);
        mv.visitMethodInsn(INVOKESPECIAL, RENDERER, "applyProperties" + SUFFIX, APPLY_DESC, false);
        mv.visitLabel(start);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, RENDERER, "controller", CONTROLLER_DESC);
        mv.visitMethodInsn(INVOKESTATIC, HELPER, "placeDrawer", "(Ljava/lang/Object;Ljava/lang/Object;)V", false);
        mv.visitLabel(end);
        mv.visitJumpInsn(GOTO, done);
        mv.visitLabel(handler);
        mv.visitInsn(POP);
        mv.visitLabel(done);
        mv.visitInsn(RETURN);
        mv.visitMaxs(2, 2);
        mv.visitEnd();
    }

    // ---------------------------------------------------------------- helper downgrade

    /**
     * Rewrites a class compiled for Java 8 as class-file version 46 and refuses
     * anything the old format or the unit's VM cannot run.
     */
    static byte[] downgrade(byte[] in) {
        ClassReader reader = new ClassReader(in);
        ClassWriter writer = new ClassWriter(0);
        ClassVisitor checker = new ClassVisitor(ASM8, writer) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                super.visit(CLASS_VERSION, access, name, null, superName, interfaces);
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                final String where = name + desc;
                MethodVisitor next = super.visitMethod(access, name, desc, null, exceptions);
                return new MethodVisitor(ASM8, next) {
                    @Override
                    public void visitInvokeDynamicInsn(String n, String d, Handle h, Object... a) {
                        throw new IllegalStateException("invokedynamic in " + where);
                    }

                    @Override
                    public void visitLdcInsn(Object value) {
                        if (value instanceof Type || value instanceof Handle) {
                            throw new IllegalStateException("class or handle constant in " + where);
                        }
                        super.visitLdcInsn(value);
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String n, String d, boolean itf) {
                        if (itf && opcode != INVOKEINTERFACE) {
                            throw new IllegalStateException("non-interface call on interface in " + where);
                        }
                        if (owner.startsWith("java/lang/StringBuilder") || owner.startsWith("java/lang/invoke/")
                                || owner.equals("java/lang/Integer") || owner.equals("java/lang/Boolean")) {
                            throw new IllegalStateException("call to " + owner + " in " + where);
                        }
                        super.visitMethodInsn(opcode, owner, n, d, itf);
                    }
                };
            }
        };
        reader.accept(checker, ClassReader.SKIP_FRAMES);
        return writer.toByteArray();
    }
}
