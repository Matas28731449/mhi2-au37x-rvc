package rvcmod.leftdrawer;

import java.util.List;

import de.audi.atip.hmi.view.Screen;
import de.audi.tghu.hmi.evo.IDrawerFocusManagerEvo;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.base.eal.AbstractWrappedNode3DText;
import de.esolutions.hmi.widgets.audi.base.eal.EALManager;
import de.esolutions.hmi.widgets.audi.base.eal.HMITerminalEAL;
import de.esolutions.hmi.widgets.audi.base.eal.IWrappedLayer;
import de.esolutions.hmi.widgets.audi.base.eal.IWrappedNode3D;
import de.esolutions.hmi.widgets.audi.base.eal.IWrappedTexture;
import de.esolutions.hmi.widgets.audi.base.eal.TextureDescription;
import de.esolutions.hmi.widgets.audi.base.eal.WrappedNode3D;
import de.esolutions.hmi.widgets.audi.base.eal.WrappedNode3DImage;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.CompositeRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.widgets.DrawerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuController;

/**
 * Puts the option drawer (the options list and its closed "hint" icon) on the
 * left side of the screen while one of the parking views is shown, and nowhere
 * else. Nothing on the screen itself (camera picture, sensors view) is touched.
 *
 * How it works
 * ------------
 * The HMI draws the open drawer and its closed icon on two render layers of
 * their own. Each layer can be mirrored; that is how the stock HMI moves the
 * drawer to the left for right-to-left languages. While a parking view is the
 * current screen this class
 *
 *  - mirrors the closed-icon layer, so the hint icon sits at the left edge;
 *  - mirrors the open-drawer layer, so the list slides in from the left, and
 *    mirrors the list panel itself back around its own box. The two mirrors
 *    cancel inside the panel: rows, text, scrollbar and background look
 *    exactly as stock (text left-aligned), only the panel is on the left;
 *  - remaps the keys that open the drawer.
 *
 * The list rows are drawn into an offscreen texture that the panel shows, so
 * they cannot be un-mirrored one by one; the panel has to be un-mirrored as a
 * whole. For that reason the open-drawer layer is only mirrored once the
 * panel's node has been found. If it cannot be found the list simply opens on
 * the right as stock, never mirror-written.
 *
 * It is called from thin wrappers patched into two stock classes:
 * DrawerFocusManager (screen changes, drawer changes, softkeys, rotary pushes)
 * and WrappedNode3D (the per-node horizontal flip).
 *
 * Runs on the unit's J9 CDC/Foundation 1.1 VM: no generics, no string
 * concatenation, no class literals, no boxing.
 */
public final class LeftDrawer {

    /** Selector values passed by the DrawerFocusManager wrappers. */
    public static final int OPTION_KEY = 0;
    public static final int SELECTION_KEY = 1;
    public static final int OPTION_DIRECTION = 2;
    public static final int SELECTION_DIRECTION = 3;

    private static final int KEY_SOFTKEY_LEFT = 9;
    private static final int JOYSTICK_EAST = 4;
    private static final int JOYSTICK_WEST = 8;
    private static final int DRAWERS_CLOSED = 16;

    /** Full-screen parking views; all four share the parking options list. */
    private static final int SCREEN_PARKING_PLA = 2100000;
    private static final int SCREEN_PARKING_CAMERA = 2100001;
    private static final int SCREEN_PARKING_TRAILER = 2100002;
    private static final int SCREEN_PARKING_SENSORS = 2100037;

    private static final int MAX_DEPTH = 64;

    private static final int NOWHERE = 0;
    /** In a mirrored drawer layer, outside the un-mirrored list panel. */
    private static final int MIRRORED = 1;
    /** Inside the list panel, where the two mirrors cancel. */
    private static final int IN_PANEL = 2;

    /** True while a parking view is shown on the owning display. */
    private static volatile boolean active;
    /** The DrawerFocusManager of the display that shows the parking view. */
    private static Object focusManager;
    private static IWrappedNode3D openNode;
    private static IWrappedNode3D closedNode;
    private static IWrappedLayer closedLayer;
    /** Node of the list panel (the option drawer's menu); null until found. */
    private static IWrappedNode3D panel;
    /** True while the open-drawer layer is mirrored; only ever true with a panel. */
    private static boolean openMirrored;
    private static boolean syncing;

    private LeftDrawer() {
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean isOpenDrawerMirrored() {
        return openMirrored;
    }

    // ------------------------------------------------------------------ screen changes

    /**
     * Called before DrawerFocusManager.setScreen runs. Switches the left
     * layout on when the new screen is a parking view and off for any other
     * screen.
     */
    public static void onScreen(Object manager, Object terminal, Object screen) {
        try {
            if (wanted(terminal, screen)) {
                EALManager eal = ((HMITerminalEAL) terminal).getEALManager();
                activate(manager, eal.getOptionDrawerNode(), eal.getOptionDrawerClosedLayer());
            } else if (manager == focusManager) {
                deactivate();
            }
        } catch (Throwable t) {
            try {
                deactivate();
            } catch (Throwable t2) {
                active = false;
            }
        }
    }

    private static boolean wanted(Object terminal, Object screen) {
        if (!(terminal instanceof HMITerminalEAL) || !(screen instanceof Screen)) {
            return false;
        }
        if (!isParkingScreen(((Screen) screen).getID())) {
            return false;
        }
        EALManager eal = ((HMITerminalEAL) terminal).getEALManager();
        // Right-to-left languages already have the drawer on the left.
        return eal != null && eal.isLTR();
    }

    public static boolean isParkingScreen(int id) {
        return id == SCREEN_PARKING_CAMERA || id == SCREEN_PARKING_SENSORS
                || id == SCREEN_PARKING_PLA || id == SCREEN_PARKING_TRAILER;
    }

    /** Switches the left layout on for the given focus manager. Safe to repeat. */
    public static void activate(Object manager, IWrappedNode3D open, IWrappedLayer closed) {
        if (open == null || closed == null) {
            deactivate();
            return;
        }
        if (active && (manager != focusManager || open != openNode || closed != closedLayer)) {
            deactivate();
        }
        focusManager = manager;
        openNode = open;
        closedLayer = closed;
        closedNode = closed.getNode();
        active = true;
        closed.setLayoutDirectionLeftToRight(false);
        refresh(closedNode, 0);
        sync();
    }

    /** Restores everything. Safe to call when nothing is switched on. */
    public static void deactivate() {
        IWrappedNode3D open = openNode;
        IWrappedLayer closed = closedLayer;
        IWrappedNode3D closedRoot = closedNode;
        IWrappedNode3D oldPanel = panel;
        boolean wasMirrored = openMirrored;
        active = false;
        focusManager = null;
        openNode = null;
        closedLayer = null;
        closedNode = null;
        panel = null;
        openMirrored = false;
        if (open != null) {
            try {
                if (wasMirrored) {
                    mirror(open, false);
                }
                refresh(open, 0);
                refresh(oldPanel, 0);
            } catch (Throwable t) {
                // keep going: the other layer must still be restored
            }
        }
        if (closed != null) {
            closed.setLayoutDirectionLeftToRight(true);
            refresh(closedRoot, 0);
        }
    }

    // ------------------------------------------------------------------ list panel

    /** Called by the DrawerFocusManager wrappers whenever the drawer may change. */
    public static void drawerChange(Object manager) {
        if (!active || manager != focusManager) {
            return;
        }
        try {
            sync();
        } catch (Throwable t) {
            // cosmetic only
        }
    }

    /**
     * Looks up the list panel's node again and brings the open-drawer layer in
     * line with it: mirrored exactly when a panel is known.
     */
    private static void sync() {
        if (!active || syncing) {
            return;
        }
        syncing = true;
        try {
            IWrappedNode3D found = null;
            try {
                found = findPanel();
            } catch (Throwable t) {
                found = null;
            }
            IWrappedNode3D old = panel;
            boolean mirrorNow = found != null;
            if (found == old && mirrorNow == openMirrored) {
                return;
            }
            panel = found;
            if (mirrorNow != openMirrored) {
                openMirrored = mirrorNow;
                mirror(openNode, mirrorNow);
            }
            refresh(openNode, 0);
            if (old != found) {
                refresh(old, 0);
                refresh(found, 0);
            }
        } finally {
            syncing = false;
        }
    }

    /** focus manager -> option drawer -> its main container -> its menu -> the menu's node. */
    private static IWrappedNode3D findPanel() {
        Object manager = focusManager;
        if (!(manager instanceof IDrawerFocusManagerEvo)) {
            return null;
        }
        Object drawer = ((IDrawerFocusManagerEvo) manager).getOptionDrawer();
        if (!(drawer instanceof DrawerController)) {
            return null;
        }
        Object main = ((DrawerController) drawer).getDrawerMain();
        MenuController menu = findMenu(main, 0);
        if (menu == null) {
            return null;
        }
        Object renderer = menu.getRenderer();
        if (!(renderer instanceof CompositeRendererHigh)) {
            return null;
        }
        IWrappedNode3D node = ((CompositeRendererHigh) renderer).getNode();
        if (node == null || node.getWidth() <= 0.0f || !isBelow(node, openNode)) {
            return null;
        }
        return node;
    }

    private static MenuController findMenu(Object widget, int depth) {
        if (widget instanceof MenuController) {
            return (MenuController) widget;
        }
        if (depth > 3 || !(widget instanceof AbstractWidget)) {
            return null;
        }
        List children = ((AbstractWidget) widget).getChildren();
        if (children == null) {
            return null;
        }
        for (int i = 0; i < children.size(); i++) {
            MenuController menu = findMenu(children.get(i), depth + 1);
            if (menu != null) {
                return menu;
            }
        }
        return null;
    }

    private static boolean isBelow(IWrappedNode3D node, IWrappedNode3D ancestor) {
        if (ancestor == null) {
            return false;
        }
        IWrappedNode3D current = node.getParent();
        for (int i = 0; current != null && i < MAX_DEPTH; i++) {
            if (current == ancestor) {
                return true;
            }
            current = current.getParent();
        }
        return false;
    }

    // ------------------------------------------------------------------ node transforms

    /** Same transform the stock WrappedLayer applies for right-to-left layouts. */
    private static void mirror(IWrappedNode3D node, boolean mirrored) {
        if (mirrored) {
            node.setScale(-1.0f, 1.0f, 1.0f);
            node.setPosition((float) node.getScreenWidth(), 0.0f, 0.0f);
        } else {
            node.setScale(1.0f, 1.0f, 1.0f);
            node.setPosition(0.0f, 0.0f, 0.0f);
        }
    }

    /** Makes every node below (and including) the given one recompute its flip. */
    private static void refresh(Object object, int depth) {
        if (depth > MAX_DEPTH || !(object instanceof WrappedNode3D)) {
            return;
        }
        WrappedNode3D node = (WrappedNode3D) object;
        node.ldRefresh();
        List children = node.getWrappedChildren();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            refresh(children.get(i), depth + 1);
        }
    }

    /**
     * Replaces WrappedNode3D.isHorizontallyFlipped; returns the stock value
     * unless the node needs one extra flip:
     *
     *  - the list panel itself, while the open-drawer layer is mirrored;
     *  - text, and images marked "do not flip", that sit in a mirrored drawer
     *    layer outside the list panel (the closed hint icon's layer), exactly
     *    as the stock HMI does for right-to-left languages.
     *
     * Nodes inside the list panel get nothing extra: the two mirrors above
     * them already cancel.
     */
    public static boolean flip(Object node, boolean flipped, boolean shouldFlipBack, boolean isLtr) {
        if (!active) {
            return flipped;
        }
        try {
            if (node == panel) {
                return openMirrored ? !flipped : flipped;
            }
            if (shouldFlipBack && isLtr && wantsFlipBack(node) && locate((IWrappedNode3D) node) == MIRRORED) {
                return !flipped;
            }
        } catch (Throwable t) {
            // fall through to the stock value
        }
        return flipped;
    }

    private static boolean wantsFlipBack(Object node) {
        if (node instanceof AbstractWrappedNode3DText) {
            return true;
        }
        if (node instanceof WrappedNode3DImage) {
            IWrappedTexture texture = ((WrappedNode3DImage) node).getTexture();
            if (texture == null) {
                return false;
            }
            TextureDescription description = texture.getDescription();
            return description != null && description.preventRTLFlip();
        }
        return false;
    }

    private static int locate(IWrappedNode3D node) {
        IWrappedNode3D open = openNode;
        IWrappedNode3D closed = closedNode;
        IWrappedNode3D list = panel;
        IWrappedNode3D current = node;
        for (int i = 0; current != null && i < MAX_DEPTH; i++) {
            if (current == closed) {
                return MIRRORED;
            }
            if (current == open) {
                return openMirrored ? MIRRORED : NOWHERE;
            }
            if (list != null && current == list && openMirrored) {
                return IN_PANEL;
            }
            current = current.getParent();
        }
        return NOWHERE;
    }

    /**
     * Called after WrappedNode3D.setParent. New drawer content may bring a new
     * list panel, and a subtree laid out before it was attached has to
     * recompute its flips.
     */
    public static void attached(Object node) {
        if (!active) {
            return;
        }
        try {
            if (!(node instanceof IWrappedNode3D)) {
                return;
            }
            IWrappedNode3D attachedNode = (IWrappedNode3D) node;
            if (isBelow(attachedNode, openNode)) {
                sync();
                refresh(node, 0);
            } else if (isBelow(attachedNode, closedNode)) {
                refresh(node, 0);
            }
        } catch (Throwable t) {
            // cosmetic only
        }
    }

    // ------------------------------------------------------------------ keys

    /**
     * Replaces the four key predicates of DrawerFocusManager while a parking
     * view is shown on the owning display; returns the stock answer otherwise.
     *
     * Left softkey toggles the option drawer, the right softkey is bound to
     * nothing. Pushing the rotary left toggles the drawer; pushing it right
     * only closes an open drawer and never opens anything.
     */
    public static boolean key(Object manager, int what, int code, int state, boolean stock) {
        if (!active || manager != focusManager) {
            return stock;
        }
        if (what == OPTION_KEY) {
            return code == KEY_SOFTKEY_LEFT;
        }
        if (what == SELECTION_KEY) {
            return false;
        }
        if (what == OPTION_DIRECTION) {
            return code == JOYSTICK_WEST;
        }
        if (what == SELECTION_DIRECTION) {
            return code == JOYSTICK_EAST && state != DRAWERS_CLOSED;
        }
        return stock;
    }
}
