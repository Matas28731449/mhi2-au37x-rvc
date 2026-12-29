package rvcmod.leftdrawer;

import java.util.List;

import de.audi.atip.hmi.view.Screen;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.base.eal.EALManager;
import de.esolutions.hmi.widgets.audi.base.eal.HMITerminalEAL;
import de.esolutions.hmi.widgets.audi.base.eal.IWrappedNode3D;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.CompositeRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.MirroredContainerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.ContainerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.IconController;
import de.esolutions.hmi.widgets.audi.evo.widgets.PartialPopupController;
import de.esolutions.hmi.widgets.audi.evo.widgets.PopupDrawerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuController;

/**
 * Puts the options list of the parking sensors popup, and the small "hint"
 * tab that shows where it opens, on the left edge of the screen while one of
 * the parking views is shown, and nowhere else.
 *
 * What is on the screen
 * ---------------------
 * When the car reverses the HMI shows two things: the parking view (camera
 * picture) as the screen, and on top of it the sensors popup, a 287 px wide
 * strip at the right edge with the car and the sensor segments. The options
 * list ("End system", volumes, ...) and its hint tab belong to that popup, not
 * to the screen: the popup has a drawer of its own (PopupDrawerController). In
 * the stock layout the tab sits on the popup's left border and the list opens
 * over the popup, against the right edge of the screen.
 *
 * What this class changes while a parking view is the current screen
 * ------------------------------------------------------------------
 *  - The list keeps its size and its inside (rows, text, drop-downs) and is
 *    only placed at the mirrored position, against the left edge, with the
 *    slide animation mirrored as well. This is the placement the stock
 *    renderer itself uses for right-to-left languages.
 *  - The hint tab is moved to the left edge and turned around, by switching
 *    on the mirroring its stock container already has for right-to-left
 *    languages.
 *  - Left softkey / rotary pushed left open and close the list. The right
 *    softkey is bound to nothing; pushing the rotary right only closes an
 *    open list. The screen's own option drawer is not reachable with the
 *    drawer keys while the popup is there (in the stock layout the popup
 *    takes the right softkey before the screen sees it, so that drawer was
 *    not reachable there either).
 *
 * The sensors popup itself and the camera picture are not touched.
 *
 * It is called from thin wrappers patched into three stock classes:
 * DrawerFocusManager (screen changes and the screen's drawer keys),
 * PopupDrawerController (the popup drawer's keys and lifetime) and
 * PopupDrawerRendererHigh (where the open list is placed).
 *
 * Runs on the unit's J9 CDC/Foundation 1.1 VM: no generics, no string
 * concatenation, no class literals, no boxing.
 */
public final class LeftDrawer {

    /** Selector values passed by the key wrappers. */
    public static final int OPTION_KEY = 0;
    public static final int SELECTION_KEY = 1;
    public static final int OPTION_DIRECTION = 2;
    public static final int SELECTION_DIRECTION = 3;

    private static final int KEY_SOFTKEY_LEFT = 9;
    private static final int JOYSTICK_EAST = 4;
    private static final int JOYSTICK_WEST = 8;
    private static final int DRAWERS_CLOSED = 16;

    /** Full-screen parking views. */
    private static final int SCREEN_PARKING_PLA = 2100000;
    private static final int SCREEN_PARKING_CAMERA = 2100001;
    private static final int SCREEN_PARKING_TRAILER = 2100002;
    private static final int SCREEN_PARKING_SENSORS = 2100037;

    /** True while a parking view is the current screen (left-to-right languages only). */
    private static volatile boolean active;
    /** The DrawerFocusManager of the display that shows the parking view. */
    private static Object focusManager;
    /** The popup drawer that is alive right now, or null. */
    private static PopupDrawerController drawer;

    /** The hint tab's container while it is moved to the left, with what it was before. */
    private static MirroredContainerController hint;
    private static int hintX;
    private static int hintY;
    private static int hintWidth;
    private static int hintHeight;
    private static boolean hintMirror;
    private static boolean hintAutoDisable;
    /** True once the popup of the current drawer has been searched for its hint tab. */
    private static boolean hintSearched;

    private LeftDrawer() {
    }

    public static boolean isActive() {
        return active;
    }

    /** True while the popup's list and tab are being shown on the left. */
    public static boolean isLeft() {
        return active && drawer != null;
    }

    // ------------------------------------------------------------------ screen changes

    /** Called before DrawerFocusManager.setScreen runs. */
    public static void onScreen(Object manager, Object terminal, Object screen) {
        try {
            if (wanted(terminal, screen)) {
                focusManager = manager;
                active = true;
            } else if (manager == focusManager) {
                active = false;
                focusManager = null;
            }
            update();
        } catch (Throwable t) {
            active = false;
            focusManager = null;
            try {
                restoreHint();
            } catch (Throwable t2) {
                hint = null;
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
        // Right-to-left languages already have the popup and its list on the left.
        return eal != null && eal.isLTR();
    }

    public static boolean isParkingScreen(int id) {
        return id == SCREEN_PARKING_CAMERA || id == SCREEN_PARKING_SENSORS
                || id == SCREEN_PARKING_PLA || id == SCREEN_PARKING_TRAILER;
    }

    // ------------------------------------------------------------------ popup drawer lifetime

    /** Called after PopupDrawerController.initializeWidget. */
    public static void popupCreated(Object widget) {
        if (!(widget instanceof PopupDrawerController)) {
            return;
        }
        if (widget != drawer) {
            restoreHint();
            drawer = (PopupDrawerController) widget;
            hintSearched = false;
        }
        update();
    }

    /** Called before PopupDrawerController.destroyWidget. */
    public static void popupDestroyed(Object widget) {
        if (widget != drawer) {
            return;
        }
        restoreHint();
        drawer = null;
        hintSearched = false;
    }

    /** Brings the hint tab in line with the current state. Cheap when nothing changed. */
    private static void update() {
        if (active && drawer != null) {
            if (hint == null && !hintSearched) {
                hintSearched = true;
                moveHint();
            }
        } else {
            restoreHint();
            hintSearched = false;
        }
    }

    // ------------------------------------------------------------------ hint tab

    /**
     * The popup holds the tab's icons in a plain container inside a "mirrored
     * container". Mirrored, that container draws a child at
     * (its x + its width - child x), turned around. It is moved so that the
     * tab's right end lands on screen x = 0: the tab then covers 0..(its width)
     * and points into the screen.
     */
    private static void moveHint() {
        AbstractWidget popup = drawer.getParent();
        if (!(popup instanceof PartialPopupController)) {
            return;
        }
        List children = popup.getChildren();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (!(child instanceof MirroredContainerController)) {
                continue;
            }
            MirroredContainerController box = (MirroredContainerController) child;
            if (box.isMirrorEnabled() && !box.isAutoDisableMirrorOnLTR()) {
                continue; // already mirrored in this language: not the layout this was made for
            }
            int right = tabRightEnd(box);
            if (right == Integer.MIN_VALUE) {
                continue;
            }
            hintX = box.getX();
            hintY = box.getY();
            hintWidth = box.getWidth();
            hintHeight = box.getHeight();
            hintMirror = box.isMirrorEnabled();
            hintAutoDisable = box.isAutoDisableMirrorOnLTR();
            hint = box;
            box.setBounds(right - popup.getX() - hintWidth, hintY, hintWidth, hintHeight);
            box.setAutoDisableMirrorOnLTR(false);
            box.setMirrorEnabled(true);
            repaint(box);
            return;
        }
    }

    /**
     * Right end, in the box's own coordinates, of the icons in the box's
     * icon-only container; Integer.MIN_VALUE if the box is not the hint tab's.
     */
    private static int tabRightEnd(MirroredContainerController box) {
        List children = box.getChildren();
        if (children == null || children.size() != 1) {
            return Integer.MIN_VALUE;
        }
        Object only = children.get(0);
        if (!(only instanceof ContainerController) || only instanceof PopupDrawerController) {
            return Integer.MIN_VALUE;
        }
        ContainerController holder = (ContainerController) only;
        List icons = holder.getChildren();
        if (icons == null || icons.size() == 0) {
            return Integer.MIN_VALUE;
        }
        int right = Integer.MIN_VALUE;
        for (int i = 0; i < icons.size(); i++) {
            Object icon = icons.get(i);
            if (!(icon instanceof IconController)) {
                return Integer.MIN_VALUE;
            }
            IconController image = (IconController) icon;
            if (image.getWidth() <= 0) {
                return Integer.MIN_VALUE;
            }
            int end = holder.getX() + image.getX() + image.getWidth();
            if (end > right) {
                right = end;
            }
        }
        return right;
    }

    private static void restoreHint() {
        MirroredContainerController box = hint;
        if (box == null) {
            return;
        }
        hint = null;
        box.setBounds(hintX, hintY, hintWidth, hintHeight);
        box.setMirrorEnabled(hintMirror);
        box.setAutoDisableMirrorOnLTR(hintAutoDisable);
        repaint(box);
    }

    private static void repaint(AbstractWidget widget) {
        try {
            widget.setCompositesDirty(true);
            widget.triggerRepaint();
        } catch (Throwable t) {
            // drawn with the next repaint anyway
        }
    }

    // ------------------------------------------------------------------ open list

    /**
     * Called after PopupDrawerRendererHigh.applyProperties has placed the
     * drawer's node at (x + slide, y). Places it at the mirrored position
     * instead (the stock renderer does the same for right-to-left languages):
     * the list ends up as far from the left edge as it was from the right
     * edge, and slides in from the left. Size and scale are not changed.
     */
    public static void placeDrawer(Object renderer, Object controller) {
        if (!active) {
            return;
        }
        if (!(controller instanceof PopupDrawerController) || !(renderer instanceof CompositeRendererHigh)) {
            return;
        }
        if (drawer == null) {
            popupCreated(controller);
        }
        if (controller != drawer) {
            return;
        }
        update();
        IWrappedNode3D node = ((CompositeRendererHigh) renderer).getNode();
        if (node == null) {
            return;
        }
        ContainerController box = (ContainerController) controller;
        float x = (float) box.getX() + box.getTransX();
        float y = (float) box.getY() + box.getTransY();
        int screenWidth = node.getScreenWidth();
        if (screenWidth <= 0) {
            return;
        }
        // The list covers [x + s*left, x + s*(left + width)] on screen, s being
        // the drawer's current scale (1 once it is open). Mirrored about the
        // middle of the screen, with the inside left as it is, that is a node
        // at screenWidth - x - s*(2*left + width).
        AbstractWidget menu = menuOf(box);
        float left = menu == null ? 0.0f : (float) menu.getX();
        float width = menu == null ? (float) box.getWidth() : (float) menu.getWidth();
        float scale = box.getScaling();
        node.setPosition((float) screenWidth - x - scale * (2.0f * left + width), y, 0.0f);
    }

    private static AbstractWidget menuOf(ContainerController box) {
        List children = box.getChildren();
        if (children == null) {
            return null;
        }
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (child instanceof MenuController) {
                return (AbstractWidget) child;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ keys

    /**
     * Replaces the four key predicates of DrawerFocusManager. While the popup's
     * list is on the left and the screen's own drawers are closed, none of the
     * drawer keys opens a screen drawer; the popup alone answers them. With a
     * screen drawer open the stock answers are kept, so it can be closed.
     */
    public static boolean key(Object manager, int what, int code, int state, boolean stock) {
        if (!active || manager != focusManager || drawer == null || state != DRAWERS_CLOSED) {
            return stock;
        }
        return false;
    }

    /**
     * Replaces the four key predicates of PopupDrawerController while a parking
     * view is shown: left softkey and rotary-left open and close the list, the
     * right softkey does nothing, rotary-right only closes an open list.
     */
    public static boolean popupKey(Object widget, int what, int code, boolean stock) {
        if (!active) {
            return stock;
        }
        if (drawer == null) {
            popupCreated(widget);
        }
        if (widget != drawer) {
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
            return code == JOYSTICK_EAST;
        }
        return stock;
    }
}
