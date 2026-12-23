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
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileFilter;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.DirectoryStream.Filter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

public final class FileHelper
{
    private static final Logger LOG = LoggerFactory.getLogger(FileHelper.class);

    private static final List<String> JUNK_FILES = List.of(".DS_Store", "Thumbs.db", "desktop.ini", ".directory");

    private FileHelper()
    {
    }

    /**
     * Lists the files in a directory, throwing an exception if the operation fails.
     * @param directory The directory to list files in.
     * @param filter A filter to apply to the files in the directory.
     * @return An array of File objects representing the files in the directory.
     * @throws IOException If an error occurs while listing the files.
     */
    public static File @NotNull [] listNonJunkFilesOrThrow(@NotNull File directory, @NotNull FileFilter filter)
        throws IOException
    {
        if (isRealDirectory(directory))
        {
            // Filter out known junk files and macOS metadata files.
            File[] files = tryListNonJunkFiles(directory, filter);
            if (files == null)
            {
                throw new IOException("An error occurred while listing files in directory: " + directory.getAbsolutePath());
            }
            else
            {
                return files;
            }
        }
        else
        {
            throw new IOException("Expected a real directory: " + directory.getAbsolutePath());
        }
    }

    @SuppressWarnings("RawFileList")
    public static File @Nullable [] tryListNonJunkFiles(@NotNull File directory, @NotNull FileFilter filter)
    {
        return directory.listFiles(file -> isNotJunk(file) && filter.accept(file));
    }

    /**
     * Lists the files in a directory, throwing an exception if the operation fails.
     * @param directory The directory to list files in.
     * @return An array of File objects representing the files in the directory.
     * @throws IOException If an error occurs while listing the files.
     */
    public static File @NotNull [] listNonJunkFilesOrThrow(@NotNull File directory)
        throws IOException
    {
        return listNonJunkFilesOrThrow(directory, f -> true);
    }

    public static File @Nullable [] tryListNonJunkFiles(@NotNull File directory)
    {
        return tryListNonJunkFiles(directory, f -> true);
    }

    @SuppressWarnings("RawFileList")
    public static Stream<Path> walkNonJunkFiles(@NotNull Path start) throws IOException
    {
        return Files.walk(start).filter(path -> isNotJunk(path.toFile()));
    }

    @SuppressWarnings("RawFileList")
    public static Stream<Path> walkNonJunkFiles(@NotNull Path start, FileVisitOption options) throws IOException
    {
        return Files.walk(start, options).filter(path -> isNotJunk(path.toFile()));
    }

    @SuppressWarnings("RawFileList")
    public static Stream<Path> walkNonJunkFiles(@NotNull Path start, int maxDepth) throws IOException
    {
        return Files.walk(start, maxDepth).filter(path -> isNotJunk(path.toFile()));
    }

    @SuppressWarnings("RawFileList")
    public static Stream<Path> walkNonJunkFiles(@NotNull Path start, int maxDepth, FileVisitOption options) throws IOException
    {
        return Files.walk(start, maxDepth, options).filter(path -> isNotJunk(path.toFile()));
    }

    @SuppressWarnings("RawFileList")
    public static @NotNull DirectoryStream<Path> newNonJunkDirectoryStream(@NotNull Path directory, @NotNull Filter<Path> filter) throws IOException
    {
        return Files.newDirectoryStream(directory, path -> isNotJunk(path.toFile()) && filter.accept(path));
    }

    public static @NotNull DirectoryStream<Path> newNonJunkDirectoryStream(@NotNull Path directory, String glob) throws IOException
    {
        // Filter construction copied from java.nio.file.Files.newDirectoryStream.

        // avoid creating a matcher if all entries are required.
        if ("*".equals(glob))
        {
            return newNonJunkDirectoryStream(directory);
        }
        else
        {
            // create a matcher and return a filter that uses it.
            FileSystem fs = directory.getFileSystem();
            PathMatcher matcher = fs.getPathMatcher(String.format("glob:%s", glob));
            Filter<Path> filter = entry -> matcher.matches(entry.getFileName());

            return newNonJunkDirectoryStream(directory, filter);
        }
    }

    public static @NotNull DirectoryStream<Path> newNonJunkDirectoryStream(@NotNull Path directory) throws IOException
    {
        return newNonJunkDirectoryStream(directory, path -> true);
    }

    private static boolean isNotJunk(@NotNull File file)
    {
        return !JUNK_FILES.contains(file.getName())
            // Check for macOS metadata files (._filename)
            && (!file.getName().startsWith("._") || !new File(file.getParent(), file.getName().substring(2)).exists());
    }

    /**
     * Checks if a file is a real directory.
     * @param subdirectory The directory to check.
     * @return true if the file is a real directory, false otherwise.
     */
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
            safeDeleteMacOSMetadata(file, expectedDirectory);
        }
        else
        {
            throw new IOException(String.format("Expected a single, normal file: %s", file.getAbsolutePath()));
        }
    }

    /**
     * Safely deletes the associated macOS metadata file for a loose file contained within a specified directory, if it exists,
     * verifying it belongs to the expected directory first.
     * @param file
     * @param expectedDirectory
     * @throws IOException
     */
    private static void safeDeleteMacOSMetadata(@NotNull File file, @NotNull File expectedDirectory) throws IOException
    {
        // Also delete the associated macOS metadata file, if it exists.
        File macOSMetadata = new File(file.getParent(), "._" + file.getName());
        if (macOSMetadata.exists())
        {
            safeDelete(macOSMetadata, expectedDirectory);
        }
    }

    /**
     * Safely deletes an empty directory contained within a specified directory, verifying it belongs to the expected directory first.
     * @param directory
     * @param containingDirectory
     * @throws IOException
     */
    public static void safeDeleteDirectory(@NotNull File directory, @NotNull File containingDirectory) throws IOException
    {
        if (isRealDirectory(directory))
        {
            safeDeleteJunkFiles(directory, containingDirectory);
            safeDelete(directory, containingDirectory);

            // Just skip metadata if the directory is the same as the containing directory
            // (and thus we don't have permission to delete the metadata that lives outside the directory).
            if (!Objects.equals(directory, containingDirectory))
            {
                // Also delete the potential macOS metadata file (._filename) that may exist in the directory.
                safeDeleteMacOSMetadata(directory,  containingDirectory);
            }
        }
        else
        {
            throw new IOException(String.format("Expected an empty directory: %s", directory.getAbsolutePath()));
        }
    }

    /**
     * Safely deletes known junk files contained within a specified directory, verifying they belong to the expected directory first.
     * @param directory
     * @param containingDirectory
     * @throws IOException
     */
    private static void safeDeleteJunkFiles(@NotNull File directory, @NotNull File containingDirectory) throws IOException
    {
        for (String junkFile : JUNK_FILES)
        {
            File file = new File(directory, junkFile);
            if (file.exists())
            {
                safeDelete(file, containingDirectory);
            }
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

    /**
     * Although this method contains a safeguard against runaway deletion via symlinks, etc.,
     * it should still be used with caution and avoided in production code that will run on a user's machine.
     * @param directory
     * @throws IOException
     */
    @SuppressWarnings("DeleteRecursive")
    public static void safeDeleteRecursive(
        @SuppressWarnings("ParameterNameDiffersFromOverriddenParameter") File directory)
        throws IOException
    {
        safeDeleteRecursive(directory, directory);
    }

    /**
     * Although this method contains a safeguard against runaway deletion via symlinks, etc.,
     * it should still be used with caution and avoided in production code that will run on a user's machine.
     * @param directory
     * @param containingDirectory
     * @throws IOException
     */
    @SuppressWarnings("DeleteRecursive")
    public static void safeDeleteRecursive(File directory, File containingDirectory) throws IOException
    {
        File[] files = listNonJunkFilesOrThrow(directory);

        for (File file : files)
        {
            if (file.isFile())
            {
                safeDeleteFile(file, containingDirectory);
            }
            else
            {
                safeDeleteRecursive(file, containingDirectory);
            }
        }

        safeDeleteDirectory(directory, containingDirectory);
    }

    /**
     * Although this method contains a safeguard against runaway deletion via symlinks, etc.,
     * it should still be used with caution and avoided in production code that will run on a user's machine.
     * @param directory
     */
    @SuppressWarnings("DeleteRecursive")
    public static void trySafeDeleteRecursive(
        @SuppressWarnings("ParameterNameDiffersFromOverriddenParameter") File directory)
    {
        trySafeDeleteRecursive(directory, directory);
    }

    /**
     * Although this method contains a safeguard against runaway deletion via symlinks, etc.,
     * it should still be used with caution and avoided in production code that will run on a user's machine.
     * @param directory
     * @param containingDirectory
     */
    @SuppressWarnings("DeleteRecursive")
    public static void trySafeDeleteRecursive(File directory, File containingDirectory)
    {
        try
        {
            safeDeleteRecursive(directory, containingDirectory);
        }
        catch (IOException e)
        {
            LOG.error("Could not delete directory recursively in {}: {}", containingDirectory, directory, e);
        }
    }
}
