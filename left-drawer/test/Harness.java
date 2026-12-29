import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;

import de.audi.atip.hmi.view.Screen;
import de.esolutions.graphics.eal.api.IINodeText;
import de.esolutions.graphics.eal.api.INode;
import de.esolutions.graphics.eal.api.INode3D;
import de.esolutions.graphics.eal.api.INode3DText;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.base.HMITerminalImpl;
import de.esolutions.hmi.widgets.audi.base.eal.AbstractWrappedNode3DText;
import de.esolutions.hmi.widgets.audi.base.eal.EALManager;
import de.esolutions.hmi.widgets.audi.base.eal.WrappedLayer;
import de.esolutions.hmi.widgets.audi.base.eal.WrappedNode3D;
import de.esolutions.hmi.widgets.audi.base.widgets.AbstractWidgetController;
import de.esolutions.hmi.widgets.audi.evo.DrawerFocusManager;
import de.esolutions.hmi.widgets.audi.evo.high.HMITerminalImplMIB2High;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.CompositeRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.menu.MenuRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.widgets.ContainerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.DrawerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuController;
import rvcmod.leftdrawer.LeftDrawer;

/**
 * Desktop test of the patched classes. The native graphics objects are faked
 * and the widget objects are created without running their constructors;
 * everything else is the real (patched) HMI code from the jar under test.
 * Run with -Xverify:all so the JVM verifies every class it loads.
 *
 * The scene copies the geometry of the parking option drawer on the 800x480
 * screen: list panel 586x325 at (179, 78), hint icon 21 px wide at x = 775,
 * sensors view 272 px wide at x = 526.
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

    static boolean ltrLanguage = true;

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

    public static void main(String[] args) throws Exception {
        System.out.println("java " + System.getProperty("java.version"));
        // the widget classes fetch their log channels from this static at class-init time
        setField(null, AbstractWidget.class, "framework", deepProxy(de.audi.atip.base.IFrameworkAccess.class));

        // ------------------------------------------------------------ scene graph
        // each layer: main node -> "ltr" node -> content
        PlainNode openMain = plain("optionDrawer.main", 800, 480);
        PlainNode openLtr = plain("optionDrawer.ltr", 800, 480);
        openMain.add(openLtr);
        PlainNode closedMain = plain("optionDrawerClosed.main", 800, 480);
        PlainNode closedLtr = plain("optionDrawerClosed.ltr", 800, 480);
        closedMain.add(closedLtr);
        PlainNode screensLtr = plain("screens.ltr", 800, 480);
        PlainNode offscreenLtr = plain("menuTexture.ltr", 800, 480);
        // on the unit the layer roots get the screen size from their viewport
        openMain.setScreenSize(800, 480);
        closedMain.setScreenSize(800, 480);
        screensLtr.setScreenSize(800, 480);
        offscreenLtr.setScreenSize(800, 480);
        WrappedLayer openLayer = new WrappedLayer(null, "optionDrawer", openMain, openLtr, 800, 480, 30);
        WrappedLayer closedLayer = new WrappedLayer(null, "optionDrawerClosed", closedMain, closedLtr, 800, 480, 20);

        // open drawer: drawer node -> sliding container -> list panel -> glass + title
        PlainNode drawerNode = plain("drawer", 0, 0);
        openLtr.add(drawerNode);
        PlainNode slide = plain("drawer.main", 100, 100);
        drawerNode.add(slide);
        PlainNode panel = plain("menu", 586, 325);
        slide.add(panel);
        panel.setPosition(179, 78, 0);
        PlainNode glass = plain("menu.glass", 586, 325);
        panel.add(glass);
        TextNode title = text("menu.title", 200, 30);
        panel.add(title);
        title.setPosition(0, -48, 0);
        // list rows live in an offscreen texture, outside every screen layer
        TextNode row = text("menu.row.text", 200, 30);
        offscreenLtr.add(row);
        row.setPosition(12, 40, 0);

        // closed hint icon (775..796) plus a text node in the same layer
        PlainNode icon = plain("closed.icon", 21, 38);
        closedLtr.add(icon);
        icon.setPosition(775, 202, 0);
        TextNode closedText = text("closed.text", 40, 20);
        closedLtr.add(closedText);
        closedText.setPosition(700, 202, 0);

        // the screen itself: sensors view at 526..798, and some text
        PlainNode sensors = plain("screen.sensorsView", 272, 440);
        screensLtr.add(sensors);
        sensors.setPosition(526, 0, 0);
        TextNode mainText = text("screen.text", 150, 30);
        screensLtr.add(mainText);
        mainText.setPosition(50, 60, 0);

        FakeNative[] panelChain = {panel.fake, slide.fake, drawerNode.fake, openLtr.fake, openMain.fake};
        FakeNative[] iconChain = {icon.fake, closedLtr.fake, closedMain.fake};
        FakeNative[] sensorsChain = {sensors.fake, screensLtr.fake};

        // ------------------------------------------------------------ terminal / managers / drawer widgets
        Object terminal = unsafeAllocate(HMITerminalImplMIB2High.class);
        EALManager manager = (EALManager) unsafeAllocate(EALManager.class);
        setField(terminal, HMITerminalImplMIB2High.class, "ealManager", manager);
        setField(terminal, HMITerminalImpl.class, "framework", deepProxy(de.audi.atip.base.IFrameworkAccess.class));
        setField(manager, EALManager.class, "terminal", terminal);
        setField(manager, EALManager.class, "optionDrawerLayer", openLayer);
        setField(manager, EALManager.class, "optionDrawerClosedLayer", closedLayer);

        Object menuRenderer = unsafeAllocate(MenuRendererHigh.class);
        setField(menuRenderer, CompositeRendererHigh.class, "node", panel);
        Object menu = unsafeAllocate(MenuController.class);
        setField(menu, MenuController.class, "renderer", menuRenderer);
        Object drawerMain = unsafeAllocate(ContainerController.class);
        ArrayList<Object> mainChildren = new ArrayList<Object>();
        mainChildren.add(menu);
        setField(drawerMain, AbstractWidgetController.class, "children", mainChildren);
        Object drawer = unsafeAllocate(DrawerController.class);
        setField(drawer, DrawerController.class, "main", drawerMain);

        Object dfm = unsafeAllocate(DrawerFocusManager.class);
        setField(dfm, DrawerFocusManager.class, "terminal", terminal);
        setField(dfm, DrawerFocusManager.class, "state", Integer.valueOf(16));
        setField(dfm, DrawerFocusManager.class, "optionDrawer", drawer);
        Object otherDfm = unsafeAllocate(DrawerFocusManager.class);
        setField(otherDfm, DrawerFocusManager.class, "terminal", terminal);

        Class<?>[] setScreenTypes = {de.audi.atip.hmi.view.IScreenData.class, Screen.class};

        System.out.println("1. stock state before any parking screen");
        check("patch inactive", !LeftDrawer.isActive());
        check("list panel spans 179..765", screenX(0, panelChain) == 179f && screenX(586, panelChain) == 765f);
        check("hint icon spans 775..796", screenX(0, iconChain) == 775f && screenX(21, iconChain) == 796f);
        check("sensors view spans 526..798", screenX(0, sensorsChain) == 526f && screenX(272, sensorsChain) == 798f);

        System.out.println("2. stock keys on a non-parking screen (through the patched wrappers)");
        check("right softkey (11) is the option key", predicate(dfm, "isKeyCodeForOptionDrawer", 11));
        check("left softkey (9) is not the option key", !predicate(dfm, "isKeyCodeForOptionDrawer", 9));
        check("left softkey (9) is the selection key", predicate(dfm, "isKeyCodeForSelectionDrawer", 9));
        check("push right (4) is the option direction", predicate(dfm, "isOptionDrawerDirection", 4));
        check("push left (8) is the selection direction", predicate(dfm, "isSelectionDrawerDirection", 8));

        System.out.println("3. a non-parking screen does nothing");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("still inactive", !LeftDrawer.isActive());
        check("list panel still at 179..765", screenX(0, panelChain) == 179f);

        System.out.println("4. parking camera screen (2100001) via the patched setScreen wrapper");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(2100001)});
        check("patch active", LeftDrawer.isActive());
        check("closed-icon layer mirrored", closedLtr.fake.sx == -1f && closedLtr.fake.tx == 800f
                && !closedLayer.isLayoutDirectionLeftToRight());
        check("open-drawer layer mirrored", LeftDrawer.isOpenDrawerMirrored() && openLtr.fake.sx == -1f && openLtr.fake.tx == 800f);
        check("hint icon now spans 4..25 from the left edge", screenX(21, iconChain) == 4f && screenX(0, iconChain) == 25f);
        check("list panel now spans 35..621", screenX(0, panelChain) == 35f && screenX(586, panelChain) == 621f);

        System.out.println("5. the inside of the list keeps its stock, left-to-right layout");
        check("panel's own left edge is still its left edge on screen (x=0 -> 35, x=586 -> 621)",
                screenX(0, panelChain) < screenX(586, panelChain));
        check("a row inset of 12 px is 12 px from the panel's left edge (47), as in stock (191 = 179 + 12)",
                screenX(12, panelChain) == 47f);
        check("title text inside the panel is not flipped (no mirror-writing, no double flip)",
                title.fake.sx == 1f && title.fake.tx == 0f);
        check("glass background inside the panel is not flipped", glass.fake.sx == 1f && glass.fake.tx == 0f);
        check("row text in the offscreen texture is untouched", row.fake.sx == 1f && row.fake.tx == 12f);
        check("text in the closed-icon layer is flipped back in place so it reads normally",
                closedText.fake.sx == -1f && closedText.fake.tx == 740f);

        System.out.println("6. the screen itself is untouched");
        check("sensors view still spans 526..798", screenX(0, sensorsChain) == 526f && screenX(272, sensorsChain) == 798f);
        check("sensors view node not flipped", sensors.fake.sx == 1f && sensors.fake.tx == 526f);
        check("screen layer not mirrored", screensLtr.fake.sx == 1f && screensLtr.fake.tx == 0f);
        check("text on the screen untouched", mainText.fake.sx == 1f && mainText.fake.tx == 50f);

        System.out.println("7. slide animation comes from the left");
        slide.setPosition(500, 0, 0); // the stock 'hidden' offset of the drawer's main container
        check("hidden list sits off the left edge (35 - 500 .. 621 - 500)", screenX(0, panelChain) == -465f && screenX(586, panelChain) == 121f);
        slide.setPosition(250, 0, 0);
        check("half way it is half way in from the left", screenX(0, panelChain) == -215f);
        slide.setPosition(0, 0, 0);
        check("fully open it is back at 35..621", screenX(0, panelChain) == 35f && screenX(586, panelChain) == 621f);

        System.out.println("8. keys while the parking screen is shown");
        check("left softkey (9) is the option key", predicate(dfm, "isKeyCodeForOptionDrawer", 9));
        check("right softkey (11) is not the option key", !predicate(dfm, "isKeyCodeForOptionDrawer", 11));
        check("right softkey (11) is not the selection key", !predicate(dfm, "isKeyCodeForSelectionDrawer", 11));
        check("left softkey (9) is not the selection key", !predicate(dfm, "isKeyCodeForSelectionDrawer", 9));
        check("push left (8) is the option direction", predicate(dfm, "isOptionDrawerDirection", 8));
        check("push right (4) is not the option direction", !predicate(dfm, "isOptionDrawerDirection", 4));
        check("push right (4) does nothing while the drawer is closed", !predicate(dfm, "isSelectionDrawerDirection", 4));
        check("push left (8) is not the selection direction", !predicate(dfm, "isSelectionDrawerDirection", 8));
        setField(dfm, DrawerFocusManager.class, "state", Integer.valueOf(8));
        check("push right (4) closes the drawer while it is open", predicate(dfm, "isSelectionDrawerDirection", 4));
        setField(dfm, DrawerFocusManager.class, "state", Integer.valueOf(16));
        check("another display's focus manager keeps stock keys", predicate(otherDfm, "isKeyCodeForOptionDrawer", 11)
                && !predicate(otherDfm, "isKeyCodeForOptionDrawer", 9));

        System.out.println("9. another display changing screens does not disturb the left layout");
        LeftDrawer.onScreen(otherDfm, terminal, screen(1234));
        check("still active and mirrored", LeftDrawer.isActive() && LeftDrawer.isOpenDrawerMirrored());

        System.out.println("10. the drawer rebuilds its list panel while the parking screen is shown");
        PlainNode panel2 = plain("menu#2", 586, 325);
        slide.add(panel2);
        panel2.setPosition(179, 78, 0);
        setField(menuRenderer, CompositeRendererHigh.class, "node", panel2);
        PlainNode glass2 = plain("menu#2.glass", 586, 325);
        panel2.add(glass2); // attaching anything below the open-drawer layer makes the patch look again
        FakeNative[] panel2Chain = {panel2.fake, slide.fake, drawerNode.fake, openLtr.fake, openMain.fake};
        check("new panel spans 35..621 with stock layout inside", screenX(0, panel2Chain) == 35f && screenX(586, panel2Chain) == 621f);
        check("old panel node is no longer flipped", panel.fake.sx == 1f && panel.fake.tx == 179f);

        System.out.println("11. list panel not there yet: the list is never shown mirror-written");
        setField(menuRenderer, CompositeRendererHigh.class, "node", null);
        callStock(dfm, "requestDrawerState", new Class<?>[] {int.class}, new Object[] {Integer.valueOf(8)});
        check("open-drawer layer falls back to the stock side", !LeftDrawer.isOpenDrawerMirrored()
                && openLtr.fake.sx == 1f && openLtr.fake.tx == 0f);
        check("panel node not flipped either", panel2.fake.sx == 1f && panel2.fake.tx == 179f);
        check("hint icon stays on the left", screenX(21, iconChain) == 4f);
        setField(menuRenderer, CompositeRendererHigh.class, "node", panel2);
        callStock(dfm, "requestDrawerState", new Class<?>[] {int.class}, new Object[] {Integer.valueOf(8)});
        check("once the panel exists, a drawer request moves the list to the left again",
                LeftDrawer.isOpenDrawerMirrored() && screenX(0, panel2Chain) == 35f && screenX(586, panel2Chain) == 621f);

        System.out.println("12. the other parking views");
        check("2100000, 2100002, 2100037 count as parking", LeftDrawer.isParkingScreen(2100000)
                && LeftDrawer.isParkingScreen(2100002) && LeftDrawer.isParkingScreen(2100037));
        check("2100030 (seat popup) does not", !LeftDrawer.isParkingScreen(2100030));

        System.out.println("13. leaving the parking screen restores everything");
        callStock(dfm, "setScreen", setScreenTypes, new Object[] {null, screen(1234)});
        check("patch inactive", !LeftDrawer.isActive() && !LeftDrawer.isOpenDrawerMirrored());
        check("open-drawer layer restored", openLtr.fake.sx == 1f && openLtr.fake.tx == 0f);
        check("closed-icon layer restored", closedLtr.fake.sx == 1f && closedLtr.fake.tx == 0f && closedLayer.isLayoutDirectionLeftToRight());
        check("list panel back at 179..765", screenX(0, panel2Chain) == 179f && screenX(586, panel2Chain) == 765f);
        check("hint icon back at 775..796", screenX(0, iconChain) == 775f && screenX(21, iconChain) == 796f);
        check("closed-layer text restored", closedText.fake.sx == 1f && closedText.fake.tx == 700f);
        check("right softkey (11) is the option key again", predicate(dfm, "isKeyCodeForOptionDrawer", 11));
        check("left softkey (9) is the selection key again", predicate(dfm, "isKeyCodeForSelectionDrawer", 9));

        System.out.println("14. right-to-left language: the stock layout is left alone");
        ltrLanguage = false;
        LeftDrawer.onScreen(dfm, terminal, screen(2100001));
        check("patch stays inactive", !LeftDrawer.isActive());
        ltrLanguage = true;

        System.out.println("15. stock horizontal flip still works");
        icon.setHorizontalFlip(true);
        check("explicitly flipped icon: scale -1, x + width", icon.fake.sx == -1f && icon.fake.tx == 796f && icon.isHorizontallyFlipped());
        icon.setHorizontalFlip(false);
        check("and back", icon.fake.sx == 1f && icon.fake.tx == 775f && !icon.isHorizontallyFlipped());

        System.out.println();
        System.out.println(checks + " checks, " + failures + " failed");
        if (failures != 0) {
            System.exit(1);
        }
    }
}
