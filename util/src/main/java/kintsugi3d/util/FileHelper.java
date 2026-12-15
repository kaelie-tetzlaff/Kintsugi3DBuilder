/*
 * Copyright (c) 2019 - 2026 Seth Berrier, Kaelie Tetzlaff, Jacob Buelow, Luke Denney, Ian Anderson, Zoe Cuthrell, Blane Suess, Isaac Tesch,
 *                           Nathaniel Willius, Atlas Collins, Simon Cao, Joe Luther, Jakob Schmucki, Nathan Sunday, Joseph O'Connor
 * Copyright (c) 2019 The Regents of the University of Minnesota
 *
 * Licensed under GPLv3
 * ( http://www.gnu.org/licenses/gpl-3.0.html )
 *
 * This code is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty
 * of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 */

package kintsugi3d.util;

import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;

public final class FileHelper
{
    private static final Logger LOG = LoggerFactory.getLogger(FileHelper.class);

    private FileHelper()
    {
    }

    public static boolean isRealDirectory(@NotNull File subdirectory)
    {
        return Files.isDirectory(subdirectory.toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Ensures that a file is actually within a directory as a safeguard against runaway deletion of files outside the cache.
     * @param file
     * @param directory
     * @return
     */
    public static boolean isFileContainedByDirectory(@NotNull File file, @NotNull File directory) throws IOException
    {
        Path directoryPath = directory.toPath().toRealPath().toAbsolutePath().normalize();
        Path filePath = file.toPath().toRealPath().toAbsolutePath().normalize();
        return filePath.startsWith(directoryPath);
    }

    public static void safeDeleteFileWithExtension(@NotNull File file, @NotNull File expectedDirectory, @NotNull String extension) throws IOException
    {
        if (file.getName().toLowerCase(Locale.ROOT).endsWith(extension))
        {
            // Guaranteed to exist barring concurrent filesystem ops, since it just came from an enumeration of files.
            safeDeleteFile(file, expectedDirectory);
        }
        else
        {
            throw new IOException(String.format("Unexpected file extension: %s", file));
        }
    }

    /**
     * Safely deletes a loose file contained within a specified directory, verifying it belongs to the expected directory first.
     */
    public static void safeDeleteFile(@NotNull File file, @NotNull File expectedDirectory) throws IOException
    {
        if (file.isFile())
        {
            safeDelete(file, expectedDirectory);
        }
        else
        {
            throw new IOException(String.format("Expected a single, normal file: %s", file.getAbsolutePath()));
        }
    }

    /**
     * Safely deletes an empty directory contained within a specified directory, verifying it belongs to the expected directory first.
     */
    public static void safeDeleteDirectory(@NotNull File directory, @NotNull File containingDirectory) throws IOException
    {
        if (isRealDirectory(directory))
        {
            safeDelete(directory, containingDirectory);
        }
        else
        {
            throw new IOException(String.format("Expected an empty directory: %s", directory.getAbsolutePath()));
        }
    }

    private static void safeDelete(@NotNull File file, @NotNull File expectedDirectory) throws IOException
    {
        if (isFileContainedByDirectory(file, expectedDirectory))
        {
            //noinspection UnvalidatedDelete
            Files.delete(file.toPath());
        }
        else
        {
            throw new IOException(String.format("Invalid file: %s.  Expected directory: %s.", file, expectedDirectory));
        }
        // Otherwise file deleted successfully.
    }

    public static boolean trySafeDeleteFileWithExtension(@NotNull File file, @NotNull File expectedDirectory, @NotNull String extension)
    {
        try
        {
            safeDeleteFileWithExtension(file, expectedDirectory, extension);
            return true;
        }
        catch (IOException e)
        {
            LOG.error("Could not delete file in {} with extension {}: {}", expectedDirectory, extension, file, e);
            return false;
        }
    }

    public static boolean trySafeDeleteFile(@NotNull File file, @NotNull File expectedDirectory)
    {
        try
        {
            safeDeleteFile(file, expectedDirectory);
            return true;
        }
        catch (IOException e)
        {
            LOG.error("Could not delete file in {}: {}", expectedDirectory, file, e);
            return false;
        }
    }

    public static boolean trySafeDeleteDirectory(@NotNull File directory, @NotNull File containingDirectory)
    {
        try
        {
            safeDeleteDirectory(directory, containingDirectory);
            return true;
        }
        catch (IOException e)
        {
            LOG.error("Could not delete empty directory in {}: {}", containingDirectory, directory, e);
            return false;
        }
    }
}
