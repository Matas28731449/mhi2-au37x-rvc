import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;

import de.audi.atip.hmi.event.JoystickEvent;
import de.audi.atip.hmi.event.KeyEvent;
import de.audi.atip.hmi.view.Screen;
import de.esolutions.hmi.widgets.audi.evo.ScreenWidgetEVO;
import de.esolutions.graphics.eal.api.IINodeText;
import de.esolutions.graphics.eal.api.INode;
import de.esolutions.graphics.eal.api.INode3D;
import de.esolutions.graphics.eal.api.INode3DText;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.base.HMITerminalImpl;
import de.esolutions.hmi.widgets.audi.base.eal.AbstractWrappedNode3DText;
import de.esolutions.hmi.widgets.audi.base.eal.EALManager;
import de.esolutions.hmi.widgets.audi.base.eal.WrappedNode3D;
import de.esolutions.hmi.widgets.audi.base.widgets.AbstractWidgetController;
import de.esolutions.hmi.widgets.audi.evo.DrawerFocusManager;
import de.esolutions.hmi.widgets.audi.evo.high.HMITerminalImplMIB2High;
import de.esolutions.hmi.widgets.audi.evo.high.RedrawContextHigh;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.CompositeRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.MirrorRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.MirroredContainerController;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.PopupDrawerRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.widgets.ContainerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.IconController;
import de.esolutions.hmi.widgets.audi.evo.widgets.LabelController;
import de.esolutions.hmi.widgets.audi.evo.widgets.PartialPopupController;
import de.esolutions.hmi.widgets.audi.evo.widgets.PopupDrawerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuController;
import rvcmod.leftdrawer.LeftDrawer;

/**
 * Desktop test of the patched classes. The native graphics objects are faked;
 * the widgets are the real stock classes (the two patched ones from the jar
 * under test), built the way the stock parking popup builds them. Run with
 * -Xverify:all so the JVM verifies every class it loads.
 *
 * The scene copies the stock sensors popup on the 800x480 screen: popup
 * 287 px wide at x = 515, line 5 px wide at popup x = 11 (screen 526..531),
 * hint tab 21 px wide at popup x = -13 (screen 502..523), options list
 * 485 px wide in a drawer at screen x = 21.
 */
public class Harness {

    static int checks;
    static int failures;

    static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
        }
        System.out.println((ok ? "  ok    " : "  FAIL  ") + what);
    }

    /** Stand-in for the native scene-graph node; records the transform it is given. */
    static class FakeNative extends INode3DText {
        float sx = 1, sy = 1, sz = 1, tx, ty, tz;
        String name;

        FakeNative(String name) {
            super(0L, false);
            this.name = name;
        }

        public String getName() { return name; }
        public boolean setName(String s) { name = s; return true; }
        public boolean isValid() { return true; }
        public boolean setOpacity(float f, boolean b) { return true; }
        public boolean remove(INode n) { return true; }
        public float getTranslationX() { return tx; }
        public float getTranslationY() { return ty; }
        public float getTranslationZ() { return tz; }
        public long getChildCount() { return 0; }
        public void dispose() { }
        public boolean clip(float a, float b, float c, float d) { return true; }
        public boolean setVisible(boolean b) { return true; }
        public boolean setTranslation(float x, float y, float z) { tx = x; ty = y; tz = z; return true; }
        public boolean setScale(float x, float y, float z) { sx = x; sy = y; sz = z; return true; }
        public boolean rotateX(float f) { return true; }
        public boolean rotateY(float f) { return true; }
        public boolean rotateZ(float f) { return true; }
        public boolean resetTransformations() { return true; }
        public boolean isVisible() { return true; }
        public boolean invalidateObject() { return true; }
        public INode3D getParent() { return null; }
        public float getOpacityRecursive() { return 1f; }
        public INode3D getChildAtIndex(long l) { return null; }
        public boolean clear() { return true; }
        public boolean addByIndex(INode3D n, int i) { return true; }
        public boolean add(INode3D n, long l) { return true; }
        protected void finalize() { }
    }

    static class FakeTextInfo extends IINodeText {
        final long w, h;

        FakeTextInfo(long w, long h) {
            super(0L, false);
            this.w = w;
            this.h = h;
        }

        public long getWidth() { return w; }
        public long getHeight() { return h; }
        protected void finalize() { }
    }

    /** A real text node (the stock abstract class, patched base) over a fake native. */
    static class TextNode extends AbstractWrappedNode3DText {
        final FakeNative fake;

        TextNode(FakeNative fake, long w, long h) {
            super(fake, new FakeTextInfo(w, h), "text", 1, null, true);
            this.fake = fake;
        }
    }

    static class PlainNode extends WrappedNode3D {
        final FakeNative fake;

        PlainNode(FakeNative fake, float w, float h) {
            super(fake, w, h, false, 1, true);
            this.fake = fake;
        }
    }

    static PlainNode plain(String name, float w, float h) {
        return new PlainNode(new FakeNative(name), w, h);
    }

    static TextNode text(String name, long w, long h) {
        return new TextNode(new FakeNative(name), w, h);
    }

    /** Screen x of a point given in the first node's own coordinates; nodes run leaf to root. */
    static float screenX(float x, FakeNative... leafToRoot) {
        for (int i = 0; i < leafToRoot.length; i++) {
            x = leafToRoot[i].tx + leafToRoot[i].sx * x;
        }
        return x;
    }

    static Object unsafeAllocate(Class<?> type) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field f = unsafeClass.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Object unsafe = f.get(null);
        return unsafeClass.getMethod("allocateInstance", Class.class).invoke(unsafe, type);
    }

    static void setField(Object target, Class<?> owner, String name, Object value) throws Exception {
        Field f = owner.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    /** A log channel that writes nothing. */
    static class QuietLog extends de.audi.atip.log.LogChannel {
        public void log(int a, String b, Object c, Object d, Object e, Object f, long g, long h, long i, int j, Throwable k) { }
        public void log(int a, int b, Object c, Object d, Object e, Object f, long g, long h, long i, int j, Throwable k) { }
    }

    static boolean ltrLanguage = true;

    /** The softkey light the HMI asked for last: a key id, 0 for "off", -1 for nothing yet. */
    static int lastLight = -1;

    static Object keyboardService() {
        Class<?> type = de.audi.atip.hmi.KbdService.class;
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, new InvocationHandler() {
            public Object invoke(Object proxy, Method m, Object[] a) {
                if (m.getName().equals("setSKIlluminationExclusive")) lastLight = ((Integer) a[0]).intValue();
                if (m.getName().equals("setSKIlluminationOff")) lastLight = 0;
                Class<?> r = m.getReturnType();
                if (r == boolean.class) return Boolean.FALSE;
                if (r == int.class) return Integer.valueOf(0);
                if (r == long.class) return Long.valueOf(0L);
                if (r == float.class) return Float.valueOf(0f);
                if (r == String.class) return "";
                return null;
            }
        });
    }

    static int light(Object dfm, int drawerKind) throws Exception {
        Method m = DrawerFocusManager.class.getDeclaredMethod("getIlluminationKey", int.class);
        m.setAccessible(true);
        return ((Integer) m.invoke(dfm, Integer.valueOf(drawerKind))).intValue();
    }

    /** Proxy that answers isLeftToRightOrientation and returns nested proxies for interfaces. */
    static Object deepProxy(Class<?> iface) {
        return Proxy.newProxyInstance(Harness.class.getClassLoader(), new Class<?>[] {iface}, new InvocationHandler() {
            public Object invoke(Object proxy, Method method, Object[] args) {
                Class<?> r = method.getReturnType();
                if (method.getName().equals("isLeftToRightOrientation")) {
                    return Boolean.valueOf(ltrLanguage);
                }
                if (method.getName().equals("hashCode")) {
                    return Integer.valueOf(System.identityHashCode(proxy));
                }
                if (method.getName().equals("equals")) {
                    return Boolean.valueOf(proxy == args[0]);
                }
                if (method.getName().equals("toString")) {
                    return "proxy";
                }
                if (r == boolean.class) return Boolean.FALSE;
                if (r == int.class) return Integer.valueOf(0);
                if (r == long.class) return Long.valueOf(0);
                if (r == float.class) return Float.valueOf(0);
                if (r == double.class) return Double.valueOf(0);
                if (r == short.class) return Short.valueOf((short) 0);
                if (r == byte.class) return Byte.valueOf((byte) 0);
                if (r == char.class) return Character.valueOf((char) 0);
                if (r.isInterface()) return deepProxy(r);
                if (r == de.audi.atip.log.LogChannel.class) return new QuietLog();
                return null;
            }
        });
    }

    static Screen screen(final int id) {
        return (Screen) Proxy.newProxyInstance(Harness.class.getClassLoader(), new Class<?>[] {Screen.class}, new InvocationHandler() {
            public Object invoke(Object proxy, Method method, Object[] args) {
                if (method.getName().equals("getID")) {
                    return Integer.valueOf(id);
                }
                Class<?> r = method.getReturnType();
                if (r == boolean.class) return Boolean.FALSE;
                if (r == int.class) return Integer.valueOf(0);
                return null;
            }
        });
    }

    static boolean predicate(Object dfm, String name, int code) throws Exception {
        Method m = DrawerFocusManager.class.getDeclaredMethod(name, int.class);
        m.setAccessible(true);
        return ((Boolean) m.invoke(dfm, Integer.valueOf(code))).booleanValue();
    }

    /** Calls a public DrawerFocusManager method; the stock part may stop without a running HMI. */
    static void callStock(Object dfm, String name, Class<?>[] types, Object[] args) throws Exception {
        try {
            DrawerFocusManager.class.getMethod(name, types).invoke(dfm, args);
            System.out.println("        (stock " + name + " returned normally)");
        } catch (InvocationTargetException e) {
            String why = String.valueOf(e.getCause());
            if (why.length() > 90) {
                why = why.substring(0, 90) + "...";
            }
            System.out.println("        (stock " + name + " stopped without a running HMI, as expected: " + why + ")");
        }
    }

    static boolean popupPredicate(Object drawer, String name, int code) throws Exception {
        Method m = PopupDrawerController.class.getDeclaredMethod(name, int.class);
        m.setAccessible(true);
        return ((Boolean) m.invoke(drawer, Integer.valueOf(code))).booleanValue();
    }

    static void setTerminal(AbstractWidget widget, Object terminal) throws Exception {
        setField(widget, AbstractWidget.class, "terminal", terminal);
        java.util.List children = widget.getChildren();
        for (int i = 0; children != null && i < children.size(); i++) {
            setTerminal((AbstractWidget) children.get(i), terminal);
        }
    }

    /** A key event whose key code is the given one (constructor argument order is probed). */
    static KeyEvent keyEvent(int code) {
        int[][] tries = {{code, 0, 0}, {0, code, 0}, {0, 0, code}};
        for (int i = 0; i < tries.length; i++) {
            KeyEvent e = new KeyEvent(null, tries[i][0], tries[i][1], tries[i][2]);
            if (e.getKeyCode() == code) {
                return e;
            }
        }
        throw new IllegalStateException("cannot build a key event");
    }

    static JoystickEvent joystickEvent(int direction) {
        int[][] tries = {{direction, 0, 0, 0}, {0, direction, 0, 0}, {0, 0, direction, 0}, {0, 0, 0, direction}};
        for (int i = 0; i < tries.length; i++) {
            JoystickEvent e = new JoystickEvent(null, tries[i][0], 0L, tries[i][1], tries[i][2], tries[i][3]);
            if (e.getDirection() == direction) {
                return e;
            }
        }
        throw new IllegalStateException("cannot build a joystick event");
    }

    /** Where the stock MirrorRendererHigh draws a point of the hint box, in screen x. */
    static float hintScreenX(PartialPopupController popup, MirroredContainerController box, boolean ltr, float local) {
        boolean mirrored = box.isMirrorEnabled() && (!box.isAutoDisableMirrorOnLTR() || !ltr);
        float nodeX = mirrored ? box.getX() + box.getWidth() : box.getX();
        return popup.getX() + nodeX + (mirrored ? -local : local);
    }

    static float[] applyProperties(PopupDrawerRendererHigh renderer, PlainNode node) throws Exception {
        Method m = PopupDrawerRendererHigh.class.getDeclaredMethod("applyProperties", RedrawContextHigh.class);
        m.setAccessible(true);
        node.fake.tx = -12345f;
        try {
            m.invoke(renderer, new Object[] {null});
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("applyProperties stopped: " + e.getCause(), e.getCause());
        }
        return new float[] {node.fake.tx, node.fake.ty};
    }

    public static void main(String[] args) throws Exception {
        System.out.println("java " + System.getProperty("java.version"));
        // the widget classes fetch their log channels from this static at class-init time
        setField(null, AbstractWidget.class, "framework", deepProxy(de.audi.atip.base.IFrameworkAccess.class));

        // ------------------------------------------------------------ terminal and drawer manager
        Object terminal = unsafeAllocate(HMITerminalImplMIB2High.class);
        EALManager manager = (EALManager) unsafeAllocate(EALManager.class);
        setField(terminal, HMITerminalImplMIB2High.class, "ealManager", manager);
        setField(terminal, HMITerminalImpl.class, "framework", deepProxy(de.audi.atip.base.IFrameworkAccess.class));
        setField(manager, EALManager.class, "terminal", terminal);
        Object dfm = unsafeAllocate(DrawerFocusManager.class);
        setField(dfm, DrawerFocusManager.class, "terminal", terminal);
        setField(dfm, DrawerFocusManager.class, "state", Integer.valueOf(16));
        setField(terminal, HMITerminalImpl.class, "drawerFocusManager", dfm);
        setField(terminal, HMITerminalImpl.class, "kbdService", keyboardService());
        Object otherDfm = unsafeAllocate(DrawerFocusManager.class);
        setField(otherDfm, DrawerFocusManager.class, "terminal", terminal);
        setField(otherDfm, DrawerFocusManager.class, "state", Integer.valueOf(16));
        Class<?>[] setScreenTypes = {de.audi.atip.hmi.view.IScreenData.class, Screen.class};

        // ------------------------------------------------------------ the sensors popup, as the stock screen file builds it
        IconController drawerShadow = new IconController();
        drawerShadow.setBounds(-100, -90, 100, 100);
        MenuController menu = new MenuController();
        menu.setBounds(0, 0, 485, 325);
        LabelController title = new LabelController();
        title.setBounds(0, -48, 485, 48);
        PopupDrawerController drawer = new PopupDrawerController();
        PopupDrawerRendererHigh drawerRenderer = new PopupDrawerRendererHigh(drawer);
        drawer.setRenderer(drawerRenderer);
        drawer.setBounds(21, 90, 400, 600);
        drawer.setHideTransformation(500.0f, 0.0f, 1.0f, 1.0f, 0.0f);
        drawer.setHideTransformationCenter(500.0f, 240.0f, 0.3f);
        drawer.add(drawerShadow);
        drawer.add(menu);
        drawer.add(title);

        IconController background = new IconController();
        background.setBounds(11, 0, 272, 440);
        IconController divider = new IconController();
        divider.setBitmaps(new int[] {127, 2100003, 2100003, 127});
        divider.setBounds(11, 0, 0, 0);
        MirroredContainerController dividerBox = new MirroredContainerController();
        dividerBox.setBounds(0, 0, 304, 480);
        dividerBox.add(divider);

        IconController tabPressed = new IconController();
        tabPressed.setBounds(0, 30, 21, 38);
        IconController tab = new IconController();
        tab.setBounds(0, 30, 21, 38);
        ContainerController tabHolder = new ContainerController();
        tabHolder.setBounds(-13, -20, 100, 100);
        tabHolder.add(tabPressed);
        tabHolder.add(tab);
        MirroredContainerController hintBox = new MirroredContainerController();
        hintBox.setBounds(0, 0, 304, 480);
        hintBox.add(tabHolder);

        PartialPopupController popup = new PartialPopupController(2100008);
        popup.setBounds(515, 0, 287, 480);
        popup.add(drawer, -1);
        popup.add(background);
        popup.add(dividerBox);
        popup.add(hintBox);
        setTerminal(popup, terminal);

        PlainNode drawerNode = plain("popupDrawer", 400, 600);
        drawerNode.setScreenSize(800, 480);
        setField(drawerRenderer, CompositeRendererHigh.class, "node", drawerNode);

        boolean stockMirror = hintBox.isMirrorEnabled();
        boolean stockAuto = hintBox.isAutoDisableMirrorOnLTR();
        Method initializeWidget = PopupDrawerController.class.getDeclaredMethod("initializeWidget");
        initializeWidget.setAccessible(true);
        Method destroyWidget = PopupDrawerController.class.getDeclaredMethod("destroyWidget");
        destroyWidget.setAccessible(true);

        System.out.println("1. stock layout, no parking screen");
        check("patch inactive", !LeftDrawer.isActive() && !LeftDrawer.isLeft());
        check("hint tab spans 502..523 (on the popup's left border)",
                hintScreenX(popup, hintBox, true, -13) == 502f && hintScreenX(popup, hintBox, true, 8) == 523f);
        check("line starts at 526", popup.getX() + dividerBox.getX() + divider.getX() == 526);
        float[] stockPos = applyProperties(drawerRenderer, drawerNode);
        float stockX = stockPos[0];
        float stockY = stockPos[1];
        System.out.println("        (stock drawer node at x=" + stockX + " y=" + stockY + " in this state)");
        check("stock renderer placed the drawer", stockX != -12345f && stockY == 90f);

        System.out.println("2. stock keys (through the patched wrappers)");
        check("screen: right softkey (11) is the option key", predicate(dfm, "isKeyCodeForOptionDrawer", 11));
        check("screen: left softkey (9) is the selection key", predicate(dfm, "isKeyCodeForSelectionDrawer", 9));
        check("screen: push right (4) is the option direction", predicate(dfm, "isOptionDrawerDirection", 4));
        check("screen: push left (8) is the selection direction", predicate(dfm, "isSelectionDrawerDirection", 8));
        check("popup: right softkey (11) is the option key", popupPredicate(drawer, "isOptionDrawerKey", 11));
        check("popup: left softkey (9) is not the option key", !popupPredicate(drawer, "isOptionDrawerKey", 9));
        check("popup: left softkey (9) is the selection key", popupPredicate(drawer, "isSelectionDrawerKey", 9));
        check("popup: push right (4) is the option direction", drawer.isOptionDrawerDirection(4) && !drawer.isOptionDrawerDirection(8));
        check("popup: push left (8) is the selection direction", drawer.isSelectionDrawerDirection(8) && !drawer.isSelectionDrawerDirection(4));
        check("light: right softkey (78) for the option drawer, left (77) for the selection drawer", light(dfm, 8) == 78 && light(dfm, 4) == 77);

        System.out.println("3. the popup appears over a non-parking screen: everything stays stock");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        initializeWidget.invoke(drawer);
        check("still inactive", !LeftDrawer.isActive() && !LeftDrawer.isLeft());
        check("hint tab still 502..523", hintScreenX(popup, hintBox, true, -13) == 502f && hintScreenX(popup, hintBox, true, 8) == 523f);
        check("drawer still at its stock place", applyProperties(drawerRenderer, drawerNode)[0] == stockX);
        check("popup keys still stock", popupPredicate(drawer, "isOptionDrawerKey", 11) && drawer.isOptionDrawerDirection(4));

        System.out.println("4. parking camera screen (2100001) with the popup alive");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        check("patch active, popup on the left", LeftDrawer.isActive() && LeftDrawer.isLeft());
        int lineAt = popup.getX() + dividerBox.getX() + divider.getX();
        System.out.println("        (line now starts at " + lineAt + ")");
        check("line starts at the left screen edge", lineAt == 0);
        check("the line's box is only shifted, not mirrored", dividerBox.getX() == -526 && dividerBox.getY() == 0 && dividerBox.getWidth() == 304
                && dividerBox.getHeight() == 480 && dividerBox.isMirrorEnabled() == stockMirror && dividerBox.isAutoDisableMirrorOnLTR() == stockAuto
                && divider.getX() == 11);
        float tabA = hintScreenX(popup, hintBox, true, 8);
        float tabB = hintScreenX(popup, hintBox, true, -13);
        System.out.println("        (hint tab now spans " + tabA + ".." + tabB + ")");
        check("hint tab spans 8..29: out of the line, into the screen", tabA == 8f && tabB == 29f);
        check("hint tab is the mirror image about the line (526..531 <-> 0..5)", tabA == 531f - 523f && tabB == 531f - 502f);
        check("hint tab starts 3 px from the line, as it ended 3 px from it before", tabA - 5f == 526f - 523f);
        check("hint tab is turned around", hintBox.isMirrorEnabled() && !hintBox.isAutoDisableMirrorOnLTR());
        check("hint tab keeps its height on screen (box y unchanged)", hintBox.getY() == 0 && tabHolder.getY() == -20 && tab.getY() == 30);
        check("the popup itself is not moved", popup.getX() == 515 && popup.getWidth() == 287 && background.getX() == 11);

        System.out.println("5. the list stays left of the popup and is shifted 6 px to the right, clear of the tab");
        float[] leftPos = applyProperties(drawerRenderer, drawerNode);
        System.out.println("        (stock renderer now puts the drawer node at x=" + leftPos[0] + " y=" + leftPos[1] + ")");
        check("stock place was 21", stockX == 21f);
        check("drawer node at 27, same height", leftPos[0] == 27f && leftPos[1] == stockY);
        check("list covers 27..512: still clear of the popup at 515", leftPos[0] + menu.getX() + menu.getWidth() == 512f && 512 < popup.getX());
        check("mirror image of the stock spacing plus 2 px: stock, tab began 4 px before the list's end (502 vs 506);"
                + " now the list begins 2 px before the tab's end (27 vs 29)", 502f - 506f + 2f == leftPos[0] - tabB);
        check("list and title keep their size and place inside the drawer",
                menu.getX() == 0 && menu.getWidth() == 485 && menu.getHeight() == 325 && title.getX() == 0 && title.getWidth() == 485
                        && drawer.getY() == 90 && drawer.getWidth() == 400 && drawer.getHeight() == 600);
        check("drawer node is not scaled or flipped", drawerNode.fake.sx == drawerNode.fake.sy && drawerNode.fake.sx > 0f);

        System.out.println("6. keys while the popup is on the left");
        check("popup: left softkey (9) is the option key", popupPredicate(drawer, "isOptionDrawerKey", 9));
        check("popup: right softkey (11) is not the option key", !popupPredicate(drawer, "isOptionDrawerKey", 11));
        check("popup: no softkey is the selection key", !popupPredicate(drawer, "isSelectionDrawerKey", 9) && !popupPredicate(drawer, "isSelectionDrawerKey", 11));
        check("popup: right softkey is no drawer key at all", !popupPredicate(drawer, "isDrawerKey", 11));
        check("popup: push left (8) opens", drawer.isOptionDrawerDirection(8) && !drawer.isOptionDrawerDirection(4));
        check("popup: push right (4) only closes an open list", drawer.isSelectionDrawerDirection(4) && !drawer.isSelectionDrawerDirection(8)
                && popupPredicate(drawer, "isDrawerDirection", 4));
        check("screen: no softkey opens a screen drawer", !predicate(dfm, "isKeyCodeForOptionDrawer", 11) && !predicate(dfm, "isKeyCodeForOptionDrawer", 9)
                && !predicate(dfm, "isKeyCodeForSelectionDrawer", 9) && !predicate(dfm, "isKeyCodeForSelectionDrawer", 11));
        check("screen: no rotary push opens a screen drawer", !predicate(dfm, "isOptionDrawerDirection", 4) && !predicate(dfm, "isOptionDrawerDirection", 8)
                && !predicate(dfm, "isSelectionDrawerDirection", 4) && !predicate(dfm, "isSelectionDrawerDirection", 8));
        setField(dfm, DrawerFocusManager.class, "state", Integer.valueOf(8));
        check("screen: with a screen drawer open the stock keys still close it", predicate(dfm, "isKeyCodeForOptionDrawer", 11)
                && predicate(dfm, "isSelectionDrawerDirection", 8));
        setField(dfm, DrawerFocusManager.class, "state", Integer.valueOf(16));
        check("another display's drawer manager keeps stock keys", predicate(otherDfm, "isKeyCodeForOptionDrawer", 11)
                && predicate(otherDfm, "isOptionDrawerDirection", 4));
        check("light: the left softkey (77) for the popup's list", light(dfm, 8) == 77);
        check("light: the selection drawer's is unchanged", light(dfm, 4) == 77);
        setField(dfm, DrawerFocusManager.class, "state", Integer.valueOf(8));
        check("light: with the screen's own option drawer open, the right softkey as in stock", light(dfm, 8) == 78);
        setField(dfm, DrawerFocusManager.class, "state", Integer.valueOf(16));
        check("light: another display's drawer manager is unchanged", light(otherDfm, 8) == 78);

        System.out.println("7. the real key handler of the popup drawer");
        drawer.setOnScreen(false); // as the stock popup does when it is shown
        check("list starts closed", !drawer.isOnScreen());
        KeyEvent right = keyEvent(11);
        press(drawer, right);
        check("right softkey: not consumed, list stays closed", !right.isConsumed() && !drawer.isOnScreen());
        JoystickEvent east = joystickEvent(4);
        move(drawer, east);
        check("push right: not consumed, list stays closed", !east.isConsumed() && !drawer.isOnScreen());
        KeyEvent left = keyEvent(9);
        press(drawer, left);
        check("left softkey: opens the list", drawer.isOnScreen());
        check("left softkey: the HMI lights the left softkey (77)", lastLight == 77);
        KeyEvent rightWhileOpen = keyEvent(11);
        press(drawer, rightWhileOpen);
        check("right softkey with the list open: stays open", drawer.isOnScreen());
        press(drawer, keyEvent(9));
        check("left softkey again: closes the list", !drawer.isOnScreen());
        check("list closed: softkey lights off", lastLight == 0);
        move(drawer, joystickEvent(8));
        check("push left: opens the list", drawer.isOnScreen());
        move(drawer, joystickEvent(4));
        check("push right with the list open: closes it", !drawer.isOnScreen());
        move(drawer, joystickEvent(8));
        move(drawer, joystickEvent(8));
        check("push left twice: opens, then closes", !drawer.isOnScreen());

        System.out.println("8. leaving the parking screen restores everything");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("patch inactive", !LeftDrawer.isActive() && !LeftDrawer.isLeft());
        check("hint box back to its stock bounds and flags", hintBox.getX() == 0 && hintBox.getY() == 0 && hintBox.getWidth() == 304
                && hintBox.getHeight() == 480 && hintBox.isMirrorEnabled() == stockMirror && hintBox.isAutoDisableMirrorOnLTR() == stockAuto);
        check("hint tab back at 502..523", hintScreenX(popup, hintBox, true, -13) == 502f && hintScreenX(popup, hintBox, true, 8) == 523f);
        check("line back at 526", dividerBox.getX() == 0 && dividerBox.getY() == 0 && dividerBox.getWidth() == 304 && dividerBox.getHeight() == 480
                && popup.getX() + dividerBox.getX() + divider.getX() == 526);
        check("list back at its stock place (21)", applyProperties(drawerRenderer, drawerNode)[0] == stockX && drawer.getX() == 21
                && drawer.getY() == 90 && drawer.getWidth() == 400 && drawer.getHeight() == 600);
        check("light back to stock", light(dfm, 8) == 78);
        check("keys back to stock", popupPredicate(drawer, "isOptionDrawerKey", 11) && !popupPredicate(drawer, "isOptionDrawerKey", 9)
                && drawer.isOptionDrawerDirection(4) && predicate(dfm, "isKeyCodeForOptionDrawer", 11));

        System.out.println("9. back on a parking screen, then the popup goes away");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        check("on the left again", LeftDrawer.isLeft() && hintScreenX(popup, hintBox, true, 8) == 8f && dividerBox.getX() == -526);
        destroyWidget.invoke(drawer);
        check("popup gone: hint box and line restored", hintBox.getX() == 0 && hintBox.isMirrorEnabled() == stockMirror
                && hintBox.isAutoDisableMirrorOnLTR() == stockAuto && dividerBox.getX() == 0);
        check("popup gone: the screen's own drawer keys are stock again", predicate(dfm, "isKeyCodeForOptionDrawer", 11)
                && predicate(dfm, "isSelectionDrawerDirection", 8));
        check("still on the parking screen, nothing on the left", LeftDrawer.isActive() && !LeftDrawer.isLeft());

        System.out.println("10. the popup appears after the parking screen is already shown");
        initializeWidget.invoke(drawer);
        check("on the left", LeftDrawer.isLeft() && hintScreenX(popup, hintBox, true, 8) == 8f && hintScreenX(popup, hintBox, true, -13) == 29f
                && dividerBox.getX() == -526);
        check("list at 27", applyProperties(drawerRenderer, drawerNode)[0] == 27f);

        System.out.println("11. every parking screen, and only those");
        int[] parking = {2100000, 2100001, 2100002, 2100037};
        for (int i = 0; i < parking.length; i++) {
            callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1)});
            callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(parking[i])});
            check("screen " + parking[i] + " puts the line and tab on the left", LeftDrawer.isLeft() && hintScreenX(popup, hintBox, true, 8) == 8f
                    && dividerBox.getX() == -526);
        }
        int[] others = {2100008, 2100003, 2100036, 2099999, 2199999, 0};
        for (int i = 0; i < others.length; i++) {
            callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(others[i])});
            check("screen " + others[i] + " leaves it stock", !LeftDrawer.isActive() && hintBox.getX() == 0 && dividerBox.getX() == 0);
        }

        System.out.println("12. a screen change on another display does not switch it off");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        callStock(otherDfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("still on the left", LeftDrawer.isLeft() && hintScreenX(popup, hintBox, true, 8) == 8f && dividerBox.getX() == -526);

        System.out.println("13. right-to-left language: stock handles it, the patch stays out");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        ltrLanguage = false;
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        check("inactive", !LeftDrawer.isActive() && hintBox.getX() == 0 && hintBox.isAutoDisableMirrorOnLTR() == stockAuto && dividerBox.getX() == 0
                && drawer.getX() == 21);
        ltrLanguage = true;

        System.out.println("14. a helper that fails never breaks the stock classes");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        check("garbage arguments are ignored", safe(new Runnable() {
            public void run() {
                LeftDrawer.onScreen(null, null, null);
                LeftDrawer.popupCreated("not a widget");
                LeftDrawer.popupDestroyed(null);
                LeftDrawer.light(null, 8, 16, 78);
                LeftDrawer.light("x", 8, 16, 78);
                LeftDrawer.popupKey(null, 0, 9, true);
                LeftDrawer.key(null, 0, 9, 16, true);
            }
        }));
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("clean at the end", !LeftDrawer.isActive() && hintBox.getX() == 0 && hintBox.isMirrorEnabled() == stockMirror && dividerBox.getX() == 0
                && drawer.getX() == 21);

        System.out.println("15. the parking view's own copy of the line (at the popup's old border, 526)");
        // camera view, as the stock screen file builds it
        IconController viewBackground = new IconController();
        viewBackground.setBitmaps(new int[] {127, 0x200B22, 127, 1007});
        viewBackground.setBounds(526, 0, 272, 480);
        IconController viewLine = new IconController();
        viewLine.setBitmaps(new int[] {127, 2100003, 2100003, 127});
        viewLine.setBounds(526, 0, 0, 0);
        MirroredContainerController viewBox = new MirroredContainerController();
        viewBox.setBounds(0, 0, 800, 480);
        viewBox.add(viewBackground);
        viewBox.add(viewLine);
        viewBox.add(new ContainerController());
        ScreenWidgetEVO camera = new ScreenWidgetEVO(2100001);
        camera.add(viewBox);
        // trailer view: the same icon, one level deeper
        IconController trailerLine = new IconController();
        trailerLine.setBitmaps(new int[] {127, 2100003, 2100003, 127});
        trailerLine.setBounds(526, 0, 0, 0);
        MirroredContainerController trailerBox = new MirroredContainerController();
        trailerBox.setBounds(0, 0, 800, 480);
        trailerBox.add(trailerLine);
        ContainerController trailerHolder = new ContainerController();
        trailerHolder.add(trailerBox);
        ScreenWidgetEVO trailer = new ScreenWidgetEVO(2100002);
        trailer.add(trailerHolder);
        // a view that carries a popup with a line of its own: popups are not searched
        IconController nestedLine = new IconController();
        nestedLine.setBitmaps(new int[] {127, 2100003, 2100003, 127});
        PartialPopupController nestedPopup = new PartialPopupController(2100009);
        nestedPopup.add(nestedLine);
        ScreenWidgetEVO sensorsView = new ScreenWidgetEVO(2100037);
        sensorsView.add(nestedPopup);
        check("the views report their ids", camera.getID() == 2100001 && trailer.getID() == 2100002 && sensorsView.getID() == 2100037);
        check("stock: the view's line is opaque", viewLine.getOpacityGuide() == 1f && trailerLine.getOpacityGuide() == 1f);

        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, camera});
        check("camera view: active, popup's line on the left", LeftDrawer.isLeft() && dividerBox.getX() == -526);
        check("camera view: its own line is fully transparent", viewLine.getOpacityGuide() == 0f);
        float drawn = -1f;
        try {
            drawn = viewLine.getRenderOpacity();
        } catch (Throwable t) {
            System.out.println("        (stock getRenderOpacity stopped without a running HMI: " + shorten(t) + ")");
        }
        System.out.println("        (stock renderer would draw the view's line with opacity " + drawn + ")");
        check("the stock renderer draws it with opacity 0", drawn == 0f);
        check("nothing else in the view is touched", viewBackground.getOpacityGuide() == 1f && viewLine.getX() == 526 && viewBox.getX() == 0);
        check("the popup's own line stays visible", divider.getOpacityGuide() == 1f);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, camera});
        check("same view again: still transparent", viewLine.getOpacityGuide() == 0f);
        callStock(otherDfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("a screen change on another display: still transparent", viewLine.getOpacityGuide() == 0f);

        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, trailer});
        check("camera view -> trailer view: camera's line back, trailer's transparent",
                viewLine.getOpacityGuide() == 1f && trailerLine.getOpacityGuide() == 0f);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, sensorsView});
        check("-> sensors view: trailer's line back, a popup inside a view is not searched",
                trailerLine.getOpacityGuide() == 1f && nestedLine.getOpacityGuide() == 1f && LeftDrawer.isActive());
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, camera});
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("leaving the parking view: the line is as it was", viewLine.getOpacityGuide() == 1f && !LeftDrawer.isActive());

        viewLine.setOpacityGuide(0.5f);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, camera});
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, camera});
        check("a line that was half transparent: hidden", viewLine.getOpacityGuide() == 0f);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("and half transparent again afterwards", viewLine.getOpacityGuide() == 0.5f);
        viewLine.setOpacityGuide(1f);

        ltrLanguage = false;
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, camera});
        check("right-to-left language: the view's line is left alone", viewLine.getOpacityGuide() == 1f && !LeftDrawer.isActive());
        ltrLanguage = true;
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});

        destroyWidget.invoke(drawer);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, camera});
        check("no popup alive: the view's line is hidden all the same", viewLine.getOpacityGuide() == 0f && !LeftDrawer.isLeft());
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("and back", viewLine.getOpacityGuide() == 1f);
        initializeWidget.invoke(drawer);
        check("clean before the last part", !LeftDrawer.isActive() && hintBox.getX() == 0 && dividerBox.getX() == 0 && drawer.getX() == 21);

        System.out.println("15b. the list is never pushed onto the popup, and never moved without a menu");
        menu.setBounds(0, 0, 480, 325);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        check("a narrower list (480) is shifted further and ends at the same place: 32..512",
                drawer.getX() == 32 && drawer.getX() + 480 == 512 && 512 < popup.getX());
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("and is put back", drawer.getX() == 21);
        menu.setBounds(0, 0, 492, 325);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        check("a wider list (492), whose mirror image would lie left of its stock place, is not moved", drawer.getX() == 21 && LeftDrawer.isLeft());
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        menu.setBounds(0, 0, 485, 325);
        drawer.remove(menu);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        check("a drawer without a menu is not moved, tab and line still go left", drawer.getX() == 21 && dividerBox.getX() == -526 && LeftDrawer.isLeft());
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        drawer.add(menu);
        check("clean again", drawer.getX() == 21 && hintBox.getX() == 0 && dividerBox.getX() == 0);

        System.out.println("16. a popup without a line: the tab alone goes to the edge");
        popup.remove(dividerBox);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        destroyWidget.invoke(drawer);
        initializeWidget.invoke(drawer);
        check("tab spans 0..21", LeftDrawer.isLeft() && hintScreenX(popup, hintBox, true, 8) == 0f && hintScreenX(popup, hintBox, true, -13) == 21f);
        check("without a line the list is not moved", drawer.getX() == 21);
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("restored", hintBox.getX() == 0 && hintBox.isMirrorEnabled() == stockMirror);

        System.out.println();
        System.out.println(checks + " checks, " + failures + " failed");
        if (failures != 0) {
            System.exit(1);
        }
    }

    /** The stock handler may stop where it reaches into parts of the HMI that are not running here. */
    static void press(PopupDrawerController drawer, KeyEvent event) {
        try {
            drawer.keyPressed(event);
        } catch (Throwable t) {
            System.out.println("        (stock handler stopped without a running HMI: " + shorten(t) + ")");
        }
    }

    static void move(PopupDrawerController drawer, JoystickEvent event) {
        try {
            drawer.keyMoved(event);
        } catch (Throwable t) {
            System.out.println("        (stock handler stopped without a running HMI: " + shorten(t) + ")");
        }
    }

    static String shorten(Throwable t) {
        String why = String.valueOf(t);
        return why.length() > 80 ? why.substring(0, 80) + "..." : why;
    }

    static boolean safe(Runnable r) {
        try {
            r.run();
            return true;
        } catch (Throwable t) {
            System.out.println("        threw " + t);
            return false;
        }
    }
}
