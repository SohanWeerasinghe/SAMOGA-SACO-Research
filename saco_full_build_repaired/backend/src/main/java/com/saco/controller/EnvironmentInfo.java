package com.saco.controller;

import com.samoga.engine.SamogaEngine;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

/** The version of the SAMOGA jar and the kind of computer it runs on. */
final class EnvironmentInfo {

    static final Map<String, String> VALUES = Map.of(
            "algorithms", algorithmVersion(),
            "java", System.getProperty("java.version"),
            "computer", System.getProperty("os.name") + " " + System.getProperty("os.arch"));

    private EnvironmentInfo() { }

    /** The start of the SHA-256 of the SAMOGA jar, so any change to it shows. */
    private static String algorithmVersion() {
        try (InputStream jar = SamogaEngine.class.getProtectionDomain()
                .getCodeSource().getLocation().openStream()) {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(jar.readAllBytes());
            return HexFormat.of().formatHex(hash).substring(0, 12);
        } catch (Exception e) {
            return "unknown";
        }
    }
}
