package rvcmod.leftdrawer;

import java.util.List;

import de.audi.atip.hmi.view.Screen;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.base.eal.EALManager;
import de.esolutions.hmi.widgets.audi.base.eal.HMITerminalEAL;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.MirroredContainerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.ContainerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.IconController;
import de.esolutions.hmi.widgets.audi.evo.widgets.PartialPopupController;
import de.esolutions.hmi.widgets.audi.evo.widgets.PopupDrawerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuController;

/**
 * Puts the hint tab of the parking sensors popup, the thin line it sits on
 * and the keys of the popup's options list on the left while one of the
 * parking views is shown, and nowhere else.
 *
 * What is on the screen
 * ---------------------
 * When the car reverses the HMI shows two things: the parking view (camera
 * picture) as the screen, and on top of it the sensors popup, a 287 px wide
 * strip at the right edge with the car and the sensor segments. The options
 * list ("End system", volumes, ...), the hint tab and the line belong to that
 * popup, not to the screen: the popup has a drawer of its own
 * (PopupDrawerController).
 *
 * In the stock layout the line runs down the popup's left border (screen x
 * 526), the tab sticks out of it to the left, and the list opens LEFT of the
 * popup, at screen x 21..506, with the right softkey. So the list is already
 * on the left.
 *
 * What this class changes while a parking view is the current screen
 * ------------------------------------------------------------------
 *  - The line is moved to the left screen edge.
 *  - The hint tab is moved with it and turned around, so it sticks out of the
 *    line into the screen, by switching on the mirroring its stock container
 *    already has for right-to-left languages.
 *  - The list is moved a few pixels to the right (to 27..512), so the tab,
 *    now at its left end, touches its corner no more than it did at its
 *    right end before. It stays left of the popup (515).
 *  - Left softkey / rotary pushed left open and close the list. The right
 *    softkey is bound to nothing; pushing the rotary right only closes an
 *    open list. The screen's own option drawer is not reachable with the
 *    drawer keys while the popup is there (in the stock layout the popup
 *    takes the right softkey before the screen sees it, so that drawer was
 *    not reachable there either).
 *  - While the list is open the left softkey is lit instead of the right.
 *  - The parking view draws a second copy of the line under the popup's, at
 *    the same place (screen x 526). That copy is made fully transparent, so
 *    no line is left where the popup's border used to be.
 *
 * The sensors popup itself, the inside of the list and the camera picture are
 * not touched.
 *
 * It is called from thin wrappers patched into two stock classes:
 * DrawerFocusManager (screen changes, the screen's drawer keys, the softkey
 * light) and PopupDrawerController (the popup drawer's keys and lifetime).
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
    private static final int OPTION_DRAWER = 8;
    /** Softkey lights: left and right of the rotary knob. */
    private static final int LIGHT_LEFT = 77;
    private static final int LIGHT_RIGHT = 78;
    /** Width of the line's image (2100003.png). Its widget has no size of its own. */
    private static final int LINE_WIDTH = 5;
    /** Extra pixels between the tab and the list, on top of the stock spacing. */
    private static final int LIST_CLEARANCE = 2;
    /** The line's image. */
    private static final int LINE_IMAGE = 2100003;
    /** How many levels of a parking view are searched for its copy of the line. */
    private static final int SEARCH_DEPTH = 4;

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

    /** The line's container while it is moved to the left, with where it was before. */
    private static MirroredContainerController line;
    private static int lineX;
    private static int lineY;
    private static int lineWidth;
    private static int lineHeight;

    /** The list's drawer while it is shifted to the right, with where it was before. */
    private static PopupDrawerController list;
    private static int listX;
    private static int listY;
    private static int listWidth;
    private static int listHeight;

    /** The parking view's own copy of the line while it is hidden, with its opacity before. */
    private static IconController screenLine;
    private static float screenLineOpacity;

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
                hideScreenLine(screen);
            } else if (manager == focusManager) {
                active = false;
                focusManager = null;
                showScreenLine();
            }
            update();
        } catch (Throwable t) {
            active = false;
            focusManager = null;
            showScreenLine();
            try {
                restoreHint();
            } catch (Throwable t2) {
                hint = null;
                line = null;
                list = null;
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

    // ------------------------------------------------------------------ line and hint tab

    /**
     * The popup holds the line's icon in one "mirrored container" and the
     * tab's icons, inside a plain container, in another. Neither is mirrored
     * in a left-to-right language.
     *
     * The line's container is only shifted, so the line starts at screen
     * x = 0. The tab's container is mirrored: it then draws a child at
     * (its x + its width - child x), turned around. It is placed so that the
     * tab is the mirror image of where it was, about the line: it sticks out
     * of the line into the screen, by as much as it stuck out to the left.
     * Without a line the tab's far end is put on screen x = 0.
     *
     * The list is mirrored about the line in the same way, as a whole and
     * without turning it around: its left end goes where the mirror image of
     * its right end is, plus LIST_CLEARANCE. It is drawn in screen
     * coordinates, not inside the popup.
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
        MirroredContainerController lineBox = null;
        MirroredContainerController tabBox = null;
        int tabRight = Integer.MIN_VALUE;
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (!(child instanceof MirroredContainerController)) {
                continue;
            }
            MirroredContainerController box = (MirroredContainerController) child;
            if (box.isMirrorEnabled() && !box.isAutoDisableMirrorOnLTR()) {
                continue; // already mirrored in this language: not the layout this was made for
            }
            if (lineBox == null && lineIcon(box) != null) {
                lineBox = box;
                continue;
            }
            if (tabBox == null) {
                int right = tabRightEnd(box);
                if (right != Integer.MIN_VALUE) {
                    tabBox = box;
                    tabRight = right;
                }
            }
        }
        if (tabBox == null) {
            return; // not the popup this was made for: leave everything as it is
        }
        int lineLeft = Integer.MIN_VALUE;
        if (lineBox != null) {
            lineLeft = popup.getX() + lineBox.getX() + lineIcon(lineBox).getX();
            lineX = lineBox.getX();
            lineY = lineBox.getY();
            lineWidth = lineBox.getWidth();
            lineHeight = lineBox.getHeight();
            line = lineBox;
            lineBox.setBounds(lineX - lineLeft, lineY, lineWidth, lineHeight);
            repaint(lineBox);
        }
        hintX = tabBox.getX();
        hintY = tabBox.getY();
        hintWidth = tabBox.getWidth();
        hintHeight = tabBox.getHeight();
        hintMirror = tabBox.isMirrorEnabled();
        hintAutoDisable = tabBox.isAutoDisableMirrorOnLTR();
        hint = tabBox;
        int x;
        if (lineLeft != Integer.MIN_VALUE) {
            // screen x of a point p of the box: before, popup x + box x + p;
            // mirrored, popup x + new x + width - p. The two add up to
            // (line's left + line's width), the mirror about the line.
            x = lineLeft + LINE_WIDTH - 2 * popup.getX() - hintX - hintWidth;
        } else {
            x = tabRight - popup.getX() - hintWidth;
        }
        tabBox.setBounds(x, hintY, hintWidth, hintHeight);
        tabBox.setAutoDisableMirrorOnLTR(false);
        tabBox.setMirrorEnabled(true);
        repaint(tabBox);
        if (lineLeft != Integer.MIN_VALUE) {
            try {
                moveList(lineLeft + LINE_WIDTH, popup.getX());
            } catch (Throwable t) {
                // the list stays where the stock layout has it
            }
        }
    }

    /**
     * Shifts the list to the right so that its left end is at
     * (mirror - its right end) + LIST_CLEARANCE, never past the given limit
     * with its right end and never to the left.
     */
    private static void moveList(int mirror, int limit) {
        PopupDrawerController box = drawer;
        int width = menuRightEnd(box);
        if (width <= 0) {
            return;
        }
        int x = mirror - (box.getX() + width) + LIST_CLEARANCE;
        if (x + width > limit) {
            x = limit - width;
        }
        if (x <= box.getX()) {
            return;
        }
        listX = box.getX();
        listY = box.getY();
        listWidth = box.getWidth();
        listHeight = box.getHeight();
        list = box;
        box.setBounds(x, listY, listWidth, listHeight);
        repaint(box);
    }

    /** Right end of the drawer's menu in the drawer's own coordinates; 0 without a menu. */
    private static int menuRightEnd(PopupDrawerController box) {
        List children = box.getChildren();
        if (children == null) {
            return 0;
        }
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (child instanceof MenuController) {
                MenuController menu = (MenuController) child;
                return menu.getX() + menu.getWidth();
            }
        }
        return 0;
    }

    /** The single icon of the line's box; null if the box is not the line's. */
    private static IconController lineIcon(MirroredContainerController box) {
        List children = box.getChildren();
        if (children == null || children.size() != 1) {
            return null;
        }
        Object only = children.get(0);
        if (only instanceof IconController) {
            return (IconController) only;
        }
        return null;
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

    /** Puts the tab, the line and the list back where the stock layout has them. */
    private static void restoreHint() {
        PopupDrawerController shifted = list;
        if (shifted != null) {
            list = null;
            shifted.setBounds(listX, listY, listWidth, listHeight);
            repaint(shifted);
        }
        MirroredContainerController box = hint;
        if (box != null) {
            hint = null;
            box.setBounds(hintX, hintY, hintWidth, hintHeight);
            box.setMirrorEnabled(hintMirror);
            box.setAutoDisableMirrorOnLTR(hintAutoDisable);
            repaint(box);
        }
        box = line;
        if (box != null) {
            line = null;
            box.setBounds(lineX, lineY, lineWidth, lineHeight);
            repaint(box);
        }
    }

    // ------------------------------------------------------------------ the parking view's own line

    /**
     * The camera view and the trailer view each hold an icon of their own
     * with the line's image, at the place of the popup's border. It is made
     * fully transparent while the view is the current screen. A failure here
     * leaves that line visible and changes nothing else.
     */
    private static void hideScreenLine(Object screen) {
        try {
            IconController icon = null;
            if (screen instanceof AbstractWidget) {
                icon = findLine((AbstractWidget) screen, SEARCH_DEPTH);
            }
            if (icon == screenLine) {
                return;
            }
            showScreenLine();
            if (icon != null) {
                screenLineOpacity = icon.getOpacityGuide();
                icon.setOpacityGuide(0.0f);
                screenLine = icon;
                repaint(icon);
            }
        } catch (Throwable t) {
            // the line stays
        }
    }

    private static void showScreenLine() {
        IconController icon = screenLine;
        if (icon == null) {
            return;
        }
        screenLine = null;
        try {
            icon.setOpacityGuide(screenLineOpacity);
            repaint(icon);
        } catch (Throwable t) {
            // the view is gone
        }
    }

    /** First icon below the widget that can show the line's image. Popups are not searched. */
    private static IconController findLine(AbstractWidget widget, int depth) {
        List children = widget.getChildren();
        if (children == null) {
            return null;
        }
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (child instanceof IconController) {
                if (showsLine((IconController) child)) {
                    return (IconController) child;
                }
            } else if (depth > 1 && child instanceof AbstractWidget && !(child instanceof PartialPopupController)) {
                IconController found = findLine((AbstractWidget) child, depth - 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean showsLine(IconController icon) {
        int[] images = icon.getBitmapIndices();
        if (images == null) {
            return false;
        }
        for (int i = 0; i < images.length; i++) {
            if (images[i] == LINE_IMAGE) {
                return true;
            }
        }
        return false;
    }

    private static void repaint(AbstractWidget widget) {
        try {
            widget.setCompositesDirty(true);
            widget.triggerRepaint();
        } catch (Throwable t) {
            // drawn with the next repaint anyway
        }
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

    // ------------------------------------------------------------------ softkey light

    /**
     * Replaces DrawerFocusManager.getIlluminationKey, which names the softkey
     * to light for a drawer. With the popup's list open (the screen's own
     * drawers are closed then) the stock answer is the right softkey; here the
     * list is opened with the left one, so that one is lit.
     */
    public static int light(Object manager, int drawerKind, int state, int stock) {
        if (active && drawer != null && manager == focusManager && drawerKind == OPTION_DRAWER
                && state == DRAWERS_CLOSED && stock == LIGHT_RIGHT) {
            return LIGHT_LEFT;
        }
        return stock;
    }
}
