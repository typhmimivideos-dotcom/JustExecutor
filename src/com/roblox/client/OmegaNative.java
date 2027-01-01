package com.roblox.client;

public class OmegaNative {
    static {
        System.loadLibrary("omega_native");
    }

    public static native String run(String script);
}
