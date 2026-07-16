/*
 * FreshLauncher - A modern Minecraft launcher
 * Copyright (c) 2024-2026 FreshLauncher Team
 *
 * Hashing utilities providing SHA-256 and other cryptographic hash functions
 * for file integrity verification and security.
 */

package com.freshlauncher.infrastructure.utils;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Utility class for computing and verifying file hashes.
 * Provides SHA-256 hashing with support for both byte arrays and files.
 */
public final class HashUtils {

    private static final int BUFFER_SIZE = 8192;
    private static final String SHA_256 = "SHA-256";

    private HashUtils() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * Computes the SHA-256 hash of a file.
     *
     * @param path the path to the file to hash
     * @return the hex-encoded SHA-256 hash string
     * @throws IOException              if the file cannot be read
     * @throws IllegalArgumentException if the path is null or the file doesn't exist
     */
    public static @NotNull String sha256(@NotNull Path path) throws IOException {
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("File does not exist: " + path);
        }
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("Path is not a file: " + path);
        }

        MessageDigest digest = getDigest(SHA_256);

        try (InputStream is = new BufferedInputStream(new FileInputStream(path.toFile()), BUFFER_SIZE);
             DigestInputStream dis = new DigestInputStream(is, digest)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            while (dis.read(buffer) != -1) {
                // Digest is automatically updated by DigestInputStream
            }
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * Computes the SHA-256 hash of a file using NIO FileChannel for better performance.
     *
     * @param path the path to the file to hash
     * @return the hex-encoded SHA-256 hash string
     * @throws IOException if the file cannot be read
     */
    public static @NotNull String sha256Fast(@NotNull Path path) throws IOException {
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("File does not exist: " + path);
        }

        MessageDigest digest = getDigest(SHA_256);

        try (FileChannel channel = FileChannel.open(path)) {
            ByteBuffer buffer = ByteBuffer.allocate(BUFFER_SIZE);
            while (channel.read(buffer) != -1) {
                buffer.flip();
                digest.update(buffer);
                buffer.clear();
            }
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * Computes the SHA-256 hash of a byte array.
     *
     * @param data the byte array to hash
     * @return the hex-encoded SHA-256 hash string
     */
    public static @NotNull String sha256(byte @NotNull [] data) {
        MessageDigest digest = getDigest(SHA_256);
        return HexFormat.of().formatHex(digest.digest(data));
    }

    /**
     * Computes the SHA-256 hash of a string.
     *
     * @param input the string to hash
     * @return the hex-encoded SHA-256 hash string
     */
    public static @NotNull String sha256(@NotNull String input) {
        return sha256(input.getBytes());
    }

    /**
     * Verifies a file's SHA-256 hash against an expected value.
     *
     * @param path     the path to the file to verify
     * @param expected the expected hex-encoded SHA-256 hash
     * @return true if the hash matches
     * @throws IOException if the file cannot be read
     */
    public static boolean verifySha256(@NotNull Path path, @NotNull String expected) throws IOException {
        String actual = sha256(path);
        return actual.equalsIgnoreCase(expected);
    }

    /**
     * Verifies a file's SHA-256 hash against an expected value (fast path using NIO).
     *
     * @param path     the path to the file to verify
     * @param expected the expected hex-encoded SHA-256 hash
     * @return true if the hash matches
     * @throws IOException if the file cannot be read
     */
    public static boolean verifySha256Fast(@NotNull Path path, @NotNull String expected) throws IOException {
        String actual = sha256Fast(path);
        return actual.equalsIgnoreCase(expected);
    }

    /**
     * Gets a MessageDigest instance for the specified algorithm.
     *
     * @param algorithm the digest algorithm name
     * @return the MessageDigest instance
     * @throws RuntimeException if the algorithm is not available
     */
    private static @NotNull MessageDigest getDigest(@NotNull String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Hash algorithm not available: " + algorithm, e);
        }
    }

    /**
     * Validates a hex-encoded hash string format.
     *
     * @param hash the hash string to validate
     * @return true if the hash is a valid hex string
     */
    public static boolean isValidHash(@Nullable String hash) {
        if (hash == null || hash.isEmpty()) return false;
        return hash.matches("^[0-9a-fA-F]{64}$");
    }
}
