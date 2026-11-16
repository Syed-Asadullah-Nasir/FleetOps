package com.fleetops.service.admin;

import com.fleetops.exception.FleetOpsException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Turns report and snapshot objects into bytes with Java serialization and back, and reads and writes
 * the export files (FR-62, FR-63, NFR-24).
 *
 * <p>Reading is strict. Only the expected class, its nested classes and a few basic {@code java.*} types
 * are accepted, because a file comes from outside. A file that was written with another
 * {@code serialVersionUID}, is damaged, or holds something else is rejected with one clear
 * {@link FleetOpsException} message and nothing else happens (FR-65). The details go to the log file,
 * never to the user (NFR-28).
 */
final class SerialCodec {

    /** The largest file or payload that is read, in bytes. */
    static final long MAX_BYTES = 32L * 1024 * 1024;

    private static final Logger LOGGER = Logger.getLogger(SerialCodec.class.getName());
    private static final String INCOMPATIBLE_MARK = "local class incompatible";

    private SerialCodec() {
    }

    /**
     * Serializes an object.
     *
     * @param object the object to write
     * @return the bytes
     * @throws FleetOpsException if the object cannot be serialized
     */
    static byte[] toBytes(Serializable object) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(object);
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Serialization failed", e);
            throw new FleetOpsException("The data could not be prepared for saving.", e);
        }
        return bytes.toByteArray();
    }

    /**
     * Reads an object of the expected class from bytes.
     *
     * @param bytes the bytes from the database or from a file; may be {@code null}
     * @param type the expected class
     * @param what what is read in words for the message, for example {@code "report"}
     * @param <T> the expected class
     * @return the object
     * @throws FleetOpsException with a clear message if the bytes are damaged, are from an incompatible
     *         version or hold something else
     */
    static <T extends Serializable> T fromBytes(byte[] bytes, Class<T> type, String what) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw damaged(what, null);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            in.setObjectInputFilter(filterFor(type));
            Object read = in.readObject();
            if (!type.isInstance(read)) {
                throw damaged(what, null);
            }
            return type.cast(read);
        } catch (InvalidClassException e) {
            if (e.getMessage() != null && e.getMessage().contains(INCOMPATIBLE_MARK)) {
                LOGGER.log(Level.WARNING, "Incompatible " + what + " data", e);
                throw new FleetOpsException("This " + what + " was made by an incompatible version of FleetOps "
                        + "and cannot be opened. Nothing was changed.", e);
            }
            throw damaged(what, e);
        } catch (IOException | ClassNotFoundException | RuntimeException e) {
            if (e instanceof FleetOpsException fleetOps) {
                throw fleetOps;
            }
            throw damaged(what, e);
        }
    }

    /**
     * Writes bytes to a file, replacing the file if it exists.
     *
     * @param file the target file
     * @param bytes the bytes to write
     * @param what what is written in words for the message, for example {@code "report"}
     * @throws FleetOpsException if the file cannot be written
     */
    static void writeFile(Path file, byte[] bytes, String what) {
        try {
            Files.write(file, bytes);
        } catch (IOException | RuntimeException e) {
            LOGGER.log(Level.WARNING, "Could not write " + file, e);
            throw new FleetOpsException("The " + what + " could not be saved to the file " + file.getFileName()
                    + ". Please check the folder and try again.", e);
        }
    }

    /**
     * Reads a whole file.
     *
     * @param file the file to read
     * @param what what is read in words for the message, for example {@code "report"}
     * @return the bytes of the file
     * @throws FleetOpsException if the file does not exist, is too large or cannot be read
     */
    static byte[] readFile(Path file, String what) {
        try {
            if (Files.size(file) > MAX_BYTES) {
                throw damaged(what, null);
            }
            return Files.readAllBytes(file);
        } catch (IOException | RuntimeException e) {
            if (e instanceof FleetOpsException fleetOps) {
                throw fleetOps;
            }
            LOGGER.log(Level.WARNING, "Could not read " + file, e);
            throw new FleetOpsException("The " + what + " file could not be read. Please check that the file "
                    + "exists and try again.", e);
        }
    }

    private static ObjectInputFilter filterFor(Class<?> type) {
        String name = type.getName();
        return ObjectInputFilter.Config.createFilter(name + ";" + name + "$*;java.lang.*;java.util.*;java.time.*;"
                + "maxdepth=20;maxrefs=200000;maxarray=1000000;!*");
    }

    private static FleetOpsException damaged(String what, Exception cause) {
        if (cause != null) {
            LOGGER.log(Level.WARNING, "Damaged " + what + " data", cause);
        }
        String message = "This " + what + " cannot be opened because it is damaged or is not a FleetOps " + what
                + " file. Nothing was changed.";
        return cause == null ? new FleetOpsException(message) : new FleetOpsException(message, cause);
    }
}
