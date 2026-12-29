package de.esolutions.graphics;

/**
 * Test-only replacement for the unit's native graphics bridge, so the fake
 * nodes in Harness can be constructed on a desktop JVM. Never shipped.
 */
public class ealswigJNI {
    public static long eal_api_INode3DText_SWIGUpcast(long p) { return p; }
    public static long eal_api_INode3D_SWIGUpcast(long p) { return p; }
    public static long eal_api_INode_SWIGUpcast(long p) { return p; }
    public static long eal_api_IINodeText_SWIGUpcast(long p) { return p; }
}
