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

package kintsugi3d.builder.state;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.io.RecentProjects;
import kintsugi3d.builder.io.ViewSetReaderFromVSET;
import kintsugi3d.builder.resources.project.ImageCache;
import kintsugi3d.builder.state.settings.GeneralSettingsModel;
import kintsugi3d.builder.util.ApplicationFolders;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public abstract class CacheModelBase implements CacheModel
{
    private static final Logger LOG = LoggerFactory.getLogger(CacheModelBase.class);

    private static final File CACHE_SIZE_FILE = new File(ApplicationFolders.getUserCacheDirectory().toFile(), "cache-size.txt");
    private static final String CLEAN_BY_SIZE_LIMIT_THREAD_NAME = "Clean Up Cache By Size Limit";

    private final @NotNull AtomicBoolean cacheCleanupInProgress;

    /**
     * Lock for multithreaded cache size calculation.
     */
    private final @NotNull Object cacheSizeCalcThreadLock;

    /**
     * This thread will be set to a non-null value while running, and null otherwise
     * to prevent multiple thread running simultaneously.
     */
    private volatile @Nullable Thread cacheSizeCalcThread;

    /**
     * Guarded by cacheSizeCalcThreadLock.
     */
    private @NotNull Collection<Runnable> cacheSizeCalcCompleteCallbacks = new ArrayList<>(1);

    protected CacheModelBase()
    {
        cacheCleanupInProgress = new AtomicBoolean(false);
        cacheSizeCalcThreadLock = new Object();
        cacheSizeCalcThread = null;
    }

    /**
     * Load cache size from file, replacing any current computed cache size and individual project cache sizes.
     * If load fails, cache size calculation will be requested for the next time the application launches.
     * @param cacheSizeLoadCallback Only runs if a real cache size was loaded successfully.
     */
    public final void initCacheSizeFromFile(Runnable cacheSizeLoadCallback)
    {
        // Must be called after object construction to avoid race conditions with subclass constructors.
        long loadedCacheSize = loadCacheSize();
        if (loadedCacheSize >= 0) // no-op if cache size was not loaded; only add a callback if we're actually loading from the file.
        {
            LOG.info("Cache size loaded from file: {}", loadedCacheSize);

            Thread currentThread = Thread.currentThread();
            synchronized (cacheSizeCalcThreadLock)
            {
                if (cacheSizeCalcThread != null)
                {
                    LOG.warn("Cache size calculation started before the cache size loaded from file could be applied.  Cache size loaded from file will be ignored.");
                    return; // Early return to prevent cache size update outside of synchronized block.
                }
                else
                {
                    cacheSizeCalcCompleteCallbacks.add(cacheSizeLoadCallback);

                    // We also want to double-check the cache size after the immediate callback runs to make sure that
                    // any inconsistencies don't persist across application launches, so schedule a cache size calculation
                    // to start as soon as the callbacks finish.
                    cacheSizeCalcCompleteCallbacks.add(this::requestCacheSizeRefresh);

                    // Set current thread as cache size calc thread to avoid a race condition with an actual cache size calculation.
                    cacheSizeCalcThread = currentThread;
                }
            }

            // Note: individual project sizes aren't saved and will need to be rebuilt if cache cleanup is requested.
            updateCacheSize(loadedCacheSize, Map.of());

            LOG.info("Cache size loaded from file successfully applied.");
        }
        else
        {
            LOG.info("No previous cache size found; requesting cache size refresh.  No prompt for cache cleanup will occur this session.");

            // Request cache size calculation for next time.
            // We just want something to populate the file,
            // so we don't need to force a full refresh if there's already a cache size calculation in progress.
            requestCacheSizeRefresh(false);
        }
    }

    /**
     *
     * @param newCacheSize
     * @param newProjectSizes
     */
    protected abstract void updateCacheSize(long newCacheSize, Map<String, Long> newProjectSizes);

    protected abstract void setCacheSizeCalcInProgress(boolean cacheSizeCalcInProgress);

    protected abstract void addCacheSizeChangeCallback(@NotNull DoubleConsumer cacheSizeChangeCallback);

    protected abstract void removeAllCacheSizeChangeCallbacks();

    protected static @NotNull Map<File, Consumer<File[]>> getDeleteMethods()
    {
        File previewCacheDir = ApplicationFolders.getPreviewImagesRootDirectory().toFile();
        File fitCacheDir = ApplicationFolders.getFitCacheRootDirectory().toFile();

        return Map.of(
            previewCacheDir, files -> tryDeletePreviewCacheFiles(previewCacheDir, files),
            fitCacheDir, files -> tryDeleteFitCacheFiles(fitCacheDir, files));
    }

    private static @NotNull Collection<File> getCleanableCacheDirectories()
    {
        return getDeleteMethods().keySet();
    }

    private static void handleCacheCleanupError(@NotNull Exception e)
    {
        LOG.error(e.toString());
        Global.state().getProjectModel().error(
            "An error occurred while cleaning up cache.  Consider deleting cache files manually.", e);
    }

    @Override
    public final void requestClearCache()
    {
        Global.state().getProjectModel().confirmClose(
            "Deleting the entire cache requires the current project to be closed.  Are you sure you want to close the current project?",
        () ->
        {
            // Project should now be closed; safe to delete everything.
            Map<File, Consumer<File[]>> deleteMethods = getDeleteMethods();

            new Thread(() ->
            {
                try
                {
                    if (cacheCleanupInProgress.compareAndSet(false, true))
                    {
                        try
                        {
                            for (var entry : deleteMethods.entrySet())
                            {
                                clearCache(entry.getKey(), entry.getValue());
                            }
                        }
                        finally
                        {
                            cacheCleanupInProgress.set(false);
                        }

                        // Refresh the cache size again to display the final reduced size (should be zero in theory).
                        // Force a refresh if a cache size calculation is in progress to make sure that it doesn't get stuck on stale data.
                        requestCacheSizeRefresh();
                    }
                    else
                    {
                        warnConcurrentCleanup();
                    }
                }
                catch (IOException e)
                {
                    handleCacheCleanupError(e);
                }
            }, "Clear Cache").start();
        });
    }

    private static void clearCache(@NotNull File directory, @NotNull Consumer<File[]> deleteMethod) throws IOException
    {
        if (!isRealDirectory(directory))
        {
            throw new NotDirectoryException(String.format("Invalid directory: %s", directory.getAbsolutePath()));
        }

        File[] projects = directory.listFiles();
        if (projects == null)
        {
            throw new NotDirectoryException(String.format("Invalid directory: %s", directory.getAbsolutePath()));
        }
        deleteMethod.accept(projects);
    }

    private static void deletePreviewCacheFiles(@NotNull File directory, File @NotNull [] projects) throws IOException
    {
        for (File project : projects)
        {
            LOG.info("Deleting preview cache for {}", project);

            if (!isRealDirectory(project))
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", project.getAbsolutePath()));
            }

            File[] resolutions = project.listFiles();
            if (resolutions == null)
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", project.getAbsolutePath()));
            }

            for (File resolution : resolutions)
            {
                if (!isRealDirectory(resolution))
                {
                    throw new NotDirectoryException(String.format("Invalid directory: %s", resolution.getAbsolutePath()));
                }

                File[] images = resolution.listFiles();
                if (images == null)
                {
                    throw new NotDirectoryException(String.format("Invalid directory: %s", resolution.getAbsolutePath()));
                }

                for (File image : images)
                {
                    // Extra check due to danger of this operation
                    String imgName = image.toString();
                    if (imgName.toLowerCase(Locale.ROOT).endsWith(".png"))
                    {
                        // Guaranteed to exist barring concurrent filesystem ops since it just came from an enumeration of files.
                        safeDeleteFile(image, directory);
                    }
                    else
                    {
                        throw new IOException(String.format("Invalid image format: %s", imgName));
                    }
                }

                // Guaranteed to exist barring concurrent filesystem ops since it just came from an enumeration of files.
                safeDeleteDirectory(resolution, directory); // Will only work if directory is empty.
            }

            // Guaranteed to exist barring concurrent filesystem ops, otherwise an exception would have thrown earlier.
            safeDeleteDirectory(project, directory); // Will only work if directory is empty.
        }
    }

    private static void tryDeletePreviewCacheFiles(@NotNull File directory, File @NotNull [] projects)
    {
        try
        {
            deletePreviewCacheFiles(directory, projects);
        }
        catch (IOException e)
        {
            handleCacheCleanupError(e);
        }
    }

    private static void deleteFitCacheFiles(@NotNull File directory, File @NotNull [] projects) throws IOException
    {
        for (File project : projects)
        {
            LOG.info("Deleting fit cache for {}", project);

            if (!isRealDirectory(project))
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", project.getAbsolutePath()));
            }
            File[] subdirectories = project.listFiles();
            if (subdirectories == null)
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", project.getAbsolutePath()));
            }

            // Debug image now lives at the root for the project's fit cache.
            File debugImg = new File(project, "debug.png");
            if (debugImg.exists())
            {
                safeDeleteFile(debugImg, directory);
            }

            for (File subdirectory : subdirectories)
            {
                if (isRealDirectory(subdirectory))
                {
                    if (subdirectory.getName().toLowerCase(Locale.ROOT).startsWith(ImageCache.SAMPLED_PREFIX))
                    {
                        deleteSampledFitCacheContents(subdirectory, directory);
                    }
                    else // Includes both blocks folders and legacy cache folders which also included sampled.
                    {
                        deleteBlockFitCacheContents(subdirectory, directory);
                    }
                }
                else
                {
                    // No loose files expected
                    throw new NotDirectoryException(String.format("Invalid directory: %s", subdirectory.getAbsolutePath()));
                }
            }

            // Guaranteed to exist barring concurrent filesystem ops, otherwise an exception would have thrown earlier.
            safeDeleteDirectory(project, directory); // Will only work if directory is empty.
        }
    }

    private static boolean isRealDirectory(File subdirectory)
    {
        return Files.isDirectory(subdirectory.toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Deletes everything inside one project's fit-cache directory: each sampled/blocks folder and
     * the images within it, then the folder itself. Stray loose files (e.g. debug.png) are removed too.
     */
    private static void deleteSampledFitCacheContents(@NotNull File targetDirectory, @NotNull File containingDirectory) throws IOException
    {
        if (!containingDirectory.exists())
        {
            throw new IOException("Containing directory does not exist.");
        }
        else if (!targetDirectory.exists())
        {
            throw new IOException("Cache directory to be deleted does not exist.");
        }
        else
        {
            // Sampled folder should only contain images.
            File[] images = targetDirectory.listFiles();
            if (images == null)
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", targetDirectory.getAbsolutePath()));
            }

            for (File image : images)
            {
                safeDeletePNGImage(image, containingDirectory);
            }

            // Guaranteed to exist barring concurrent filesystem ops, given guard condition above.
            safeDeleteDirectory(targetDirectory, containingDirectory); // Will only work if directory is empty.
        }
    }

    /**
     * Deletes everything inside one project's fit-cache directory: each sampled/blocks folder and
     * the images within it, then the folder itself. Stray loose files (e.g. debug.png) are removed too.
     */
    private static void deleteBlockFitCacheContents(@NotNull File targetDirectory, @NotNull File containingDirectory) throws IOException
    {
        if (!containingDirectory.exists())
        {
            throw new IOException("Containing directory does not exist.");
        }
        else if (!targetDirectory.exists())
        {
            throw new IOException("Cache directory to be deleted does not exist.");
        }
        else
        {
            // Legacy debug.png (used to be written next to the sampled and blocks folders)
            File debugImg = new File(targetDirectory, "debug.png");
            if (debugImg.exists())
            {
                safeDeleteFile(debugImg, containingDirectory);
            }

            // Legacy caches (before sample locations moved out of the cache and sampled images separated out)
            // also stored sampleLocations.txt at the top level of each resolution folder.
            File sampleLocations = new File(targetDirectory, "sampleLocations.txt");
            if (sampleLocations.exists())
            {
                safeDeleteDirectory(sampleLocations, containingDirectory);
            }

            // Everything left should be chunks folders (including the sampled folder for legacy caches)
            File[] chunks = targetDirectory.listFiles();
            if (chunks == null)
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", targetDirectory.getAbsolutePath()));
            }

            for (File chunk : chunks)
            {
                if (isRealDirectory(chunk))
                {
                    File[] images = chunk.listFiles();
                    if (images == null)
                    {
                        throw new NotDirectoryException(String.format("Invalid chunk: %s", chunk.getAbsolutePath()));
                    }

                    for (File image : images)
                    {
                        safeDeletePNGImage(image, containingDirectory);
                    }

                    // Guaranteed to exist barring concurrent filesystem ops, since it just came from an enumeration of files.
                    safeDeleteDirectory(chunk, containingDirectory);
                }
                else
                {
                    throw new NotDirectoryException(String.format("Invalid chunk: %s", chunk.getAbsolutePath()));
                }
            }

            // Guaranteed to exist barring concurrent filesystem ops, given guard condition above.
            safeDeleteDirectory(targetDirectory, containingDirectory); // Will only work if directory is empty.
        }
    }

    private static void tryDeleteFitCacheFiles(@NotNull File directory, File @NotNull [] projects)
    {
        try
        {
            deleteFitCacheFiles(directory, projects);
        }
        catch (IOException e)
        {
            handleCacheCleanupError(e);
        }
    }

    /**
     * Ensures that a file is actually within a directory as a safeguard against runaway deletion of files outside the cache.
     * @param file
     * @param directory
     * @return
     */
    private static boolean isFileContainedByDirectory(@NotNull File file, @NotNull File directory)
    {
        try
        {
            Path directoryPath = directory.toPath().toRealPath().toAbsolutePath().normalize();
            Path filePath = file.toPath().toRealPath().toAbsolutePath().normalize();
            return filePath.startsWith(directoryPath);
        }
        catch (IOException e)
        {
            LOG.warn("Error resolving toRealPath().");
            return false;
        }
    }

    private static void safeDeletePNGImage(File image, @NotNull File containingDirectory) throws IOException
    {
        if (image.getName().toLowerCase(Locale.ROOT).endsWith(".png"))
        {
            // Guaranteed to exist barring concurrent filesystem ops, since it just came from an enumeration of files.
            safeDeleteFile(image, containingDirectory);
        }
        else
        {
            throw new IOException(String.format("Invalid image format: %s", image));
        }
    }

    /**
     * Safely deletes a loose file contained within a specified directory, verifying it belongs to the expected directory first.
     */
    private static void safeDeleteFile(@NotNull File file, @NotNull File expectedDirectory) throws IOException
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
    private static void safeDeleteDirectory(@NotNull File file, @NotNull File expectedDirectory) throws IOException
    {
        if (isRealDirectory(file))
        {
            safeDelete(file, expectedDirectory);
        }
        else
        {
            throw new IOException(String.format("Expected an empty directory: %s", file.getAbsolutePath()));
        }
    }


    private static void safeDelete(@NotNull File file, @NotNull File expectedDirectory) throws IOException
    {
        if (isFileContainedByDirectory(file, expectedDirectory))
        {
            Files.delete(file.toPath());
        }
        else
        {
            throw new IOException(String.format("Invalid file: %s.  Expected directory: %s.", file, expectedDirectory));
        }
        // Otherwise file deleted successfully.
    }

    @Override
    public final void requestCleanUpBothCaches(@NotNull Map<File, Consumer<File[]>> deleteMethods)
    {
        new Thread(() -> cleanCacheSubDirs(deleteMethods), "Clean Up Cache").start();
    }

    /**
     * Cleans up the cache based on user settings, and then refreshes the cache size.
     *
     * @param deleteMethods
     */
    private void cleanCacheSubDirs(@NotNull Map<File, Consumer<File[]>> deleteMethods)
    {
        if (cacheCleanupInProgress.compareAndSet(false, true))
        {
            // Flag just to check if we get to the end without an exception being thrown.
            // If it doesn't get to the end, this thread must release the lock (cacheCleanupInProgress).
            // Otherwise, it will be handled by an asynchronous thread.
            // Assume unsuccessful until it reaches the end.
            boolean responsibleForLockRelease = true;

            try
            {
                GeneralSettingsModel settingsModel = Global.state().getSettingsModel();

                for (var deleteMethod : deleteMethods.entrySet())
                {
                    File directory = deleteMethod.getKey();

                    if (isRealDirectory(directory))
                    {
                        // Select only cache directories that are not in the recently opened projects welcome dialogue.
                        Collection<File> deletableProjects = new HashSet<>(0);
                        List<File> nonRecentProjects = new ArrayList<>(Arrays.asList(listFiles(directory)));
                        List<File> oldProjects = new ArrayList<>(Arrays.asList(listFiles(directory)));

                        if (settingsModel.getBoolean("recentPromptEnabled"))
                        {
                            filterByRecentProjectLimit(directory, nonRecentProjects);
                            deletableProjects.addAll(nonRecentProjects);
                        }

                        if (settingsModel.getBoolean("fileAgePromptEnabled"))
                        {
                            filterByFileAgeLimit(oldProjects);
                            deletableProjects.addAll(oldProjects);
                        }

                        // Don't delete the current project.
                        deletableProjects.removeIf(file ->
                            Global.io().isProjectOpen() &&
                                Objects.equals(file.getName(), Global.io().getLoadedViewSet().getUUID().toString()));

                        // Perform cache deletion on directories still in oldProjects.
                        File[] deletableProjectsArr = deletableProjects.toArray(File[]::new);

                        deleteMethod.getValue().accept(deletableProjectsArr);
                    }
                }

                // Recalculate the size of the cache after cleaning up files by age or by presence in recent files list.
                // Even if we still need to remove more projects due to cache size limit, it is necessary to first refresh
                // the cache size because a user could, in theory, delete one of the more recent projects from their hard drive
                // and then purge the recent files list manually.  The non-recent cache cleanup will then delete that project's
                // cache, meaning that it may be possible to keep the cache for one or more older projects that have not been
                // deleted while keeping within the cache size limit.
                // On the other hand, if the cache size limit is not enabled, this will just be the final refresh.
                requestCacheSizeRefresh(null,
                    // Callback will be on the JavaFX thread so we need to spawn a new thread
                    () -> new Thread(() ->
                    {
                        try
                        {
                            double cacheSizeGB = getCacheSizeGB();
                            if (settingsModel.getBoolean("sizePromptEnabled")
                                // Double check that there is actually a real value for newCacheSizeGB (otherwise it will be negative).
                                // (Probably not an issue unless cacheSizeLimit is negative, which shouldn't be allowed but is theoretically possible.)
                                && cacheSizeGB > 0 && cacheSizeGB > settingsModel.getFloat("cacheSizeLimit"))
                            {
                                // This method will keep deleting projects until we're within the cache size limit.
                                cleanUpBySizeLimit();

                                // Refresh the cache size again to display the final reduced size.
                                // Force a refresh if a cache size calculation is in progress to make sure that it doesn't get stuck on stale data.
                                requestCacheSizeRefresh();
                            }
                        }
                        finally
                        {
                            cacheCleanupInProgress.set(false);
                        }
                    }, CLEAN_BY_SIZE_LIMIT_THREAD_NAME).start(),
                    // Force a complete refresh here because we want to make sure we're working from the most up-to-date cache size
                    // (otherwise we might clear more than needed).
                    // This is particularly important in case of a race condition where something triggered cache size calculation
                    // in the middle of the previous cache cleanup phase.
                    true);

                responsibleForLockRelease = false;
            }
            finally
            {
                if (responsibleForLockRelease)
                {
                    // If the flag was never set, then an exception was thrown,
                    // and we should just indicate that cache cleanup is no longer "in progress."
                    cacheCleanupInProgress.set(false);
                }
            }
        }
        else
        {
            warnConcurrentCleanup();
        }
    }

    private static File @NotNull [] listFiles(@NotNull File directory)
    {
        return Objects.requireNonNull(directory.listFiles(), "An error occurred while listing files in the cache directory.");
    }

    private static void filterByRecentProjectLimit(File directory, @NotNull List<File> oldProjects)
    {
        List<UUID> recentUUIDs = getRecentUUIDs(Global.state().getSettingsModel().getInt("recentProjectLimit"));
        for (UUID recentUUID : recentUUIDs)
        {
            String cachePathFromUUID = String.format("%s%s%s", directory, File.separator, recentUUID.toString());
            // Traverse backwards to not skip indices from removal
            for (int i = oldProjects.size() - 1; i >= 0; i--)
            {
                if (oldProjects.get(i).toString().equals(cachePathFromUUID))
                {
                    oldProjects.remove(i);
                }
            }
        }
    }

    private static void filterByFileAgeLimit(@NotNull List<File> projects)
    {
        for (int i = projects.size() - 1; i >= 0; i--)
        {
            try
            {
                Instant lastModified = Files.getLastModifiedTime(projects.get(i).toPath()).toInstant();
                Instant limit = LocalDateTime.now().minusDays(Global.state().getSettingsModel().getInt("fileAgeLimit"))
                    .atZone(ZoneId.systemDefault()).toInstant();
                if (lastModified.isAfter(limit))
                {
                    projects.remove(i);
                }
            }
            catch (IOException | RuntimeException e)
            {
                LOG.error("Error while finding cache file for cleanup", e);
            }
        }
    }

    private void cleanUpBySizeLimit()
    {
        Map<String, Collection<File>> cleanableCacheProjects = getCleanableCacheProjects();

        List<String> retainedProjectIDs =
            cleanableCacheProjects.entrySet().stream()
                .sorted(Comparator.comparingLong(
                        (Entry<String, Collection<File>> entry) -> // sort with least recently modified (i.e. "oldest") first
                            entry.getValue().stream()
                                .mapToLong(File::lastModified).max() // find most recent modification over various cache directories (i.e. preview, fit)
                                .orElse(0L)) // shouldn't really ever need the default
                    .reversed()) // Reverse so that the oldest projects are now last.
                .map(Entry::getKey) // Keep just the key / project ID
                .collect(Collectors.toCollection(ArrayList<String>::new)); // Explicit ArrayList constructor to ensure mutability

        long prevCacheSize;
        Map<String, Long> prevProjectSizes;

        // Prevent race condition, as the project size map and the total cache size could be updated
        // as a result of a concurrent cache size recalculation.
        // We just get a snapshot here and work off that snapshot.
        // It's possible that the contents on disk will no longer reflect this but our best bet is still to just
        // optimize with the information that we had when the process started.
        synchronized (cacheSizeCalcThreadLock)
        {
            prevCacheSize = getCacheSizeBytes();
            prevProjectSizes = getProjectSizes();
        }

        if (prevCacheSize > 0)
        {
            if (prevProjectSizes.isEmpty())
            {
                LOG.info("Missing project cache sizes (total cache size is {} bytes); rebuilding project cache sizes.", prevCacheSize);

                // Missing individual project cache sizes (i.e. total cache size loaded from file on startup);
                // rebuild project cache sizes and try again.
                // If a concurrent request is already building the cache size info, that's fine; we just need a consistent state to work from.
                requestCacheSizeRefresh(null,
                    () -> new Thread(() ->
                    {
                        // Check for a concurrent process that started while recalculating cache size.
                        if (cacheCleanupInProgress.compareAndSet(false, true))
                        {
                            try
                            {
                                cleanUpBySizeLimit();
                            }
                            finally
                            {
                                cacheCleanupInProgress.set(false);
                            }

                            // Request a full refresh after cleaning up.
                            requestCacheSizeRefresh();
                        }
                        else
                        {
                            warnConcurrentCleanup();
                        }
                    }, CLEAN_BY_SIZE_LIMIT_THREAD_NAME).start(),
                    false);
            }
            else
            {
                long freedSpace = 0;
                int oldestProjectIndex = retainedProjectIDs.size() - 1;

                while (oldestProjectIndex >= 0 &&
                    (prevCacheSize - freedSpace) * BYTES_TO_GB > Math.max(0, Global.state().getSettingsModel().getDouble("cacheSizeLimit")))
                {
                    String oldestProjectID = retainedProjectIDs.get(oldestProjectIndex);
                    Long projectSize = prevProjectSizes.get(oldestProjectID);

                    if (projectSize != null
                        && isNotCurrentLoadedProject(oldestProjectID)) // Make sure we skip the current project which can't be cleaned up right now.
                    {
                        freedSpace += projectSize;
                        retainedProjectIDs.remove(oldestProjectIndex);
                    }
                    // If projectSizes doesn't contain the key, that probably means that a new project cache was generated
                    // concurrently that isn't in the map that we had when the cache sizes were calculated.
                    // Just skip it for now as it has no impact on our current disk space calculation.

                    // Regardless of which case, we always want to move to the next index.
                    oldestProjectIndex--;
                }

                // Convert to hash table for more efficient lookup.
                Collection<String> retainedProjectIDSet = new HashSet<>(retainedProjectIDs);

                Collection<File> cacheDirsToClean = cleanableCacheProjects.entrySet().stream()
                    // Skip any projects that were designated for retention.
                    .filter(entry -> !retainedProjectIDSet.contains(entry.getKey()))
                    .filter(entry -> isNotCurrentLoadedProject(entry.getKey()))
                    // Flatten to a stream of individual cache directories (for a specific project and a specific cache type)
                    .flatMap(entry -> entry.getValue().stream())
                    .collect(Collectors.toList());

                for (var deleteMethod : getDeleteMethods().entrySet())
                {
                    // Clean up just the directories that are under the specific cache type (i.e. fit, preview)
                    deleteMethod.getValue().accept(cacheDirsToClean.stream()
                        .filter(cacheDir -> Objects.equals(deleteMethod.getKey(), cacheDir.getParentFile()))
                        .toArray(File[]::new));
                }
            }
        }
        else
        {
            LOG.warn("Could not clean up cache by size limit since the total cache size is unknown.");
        }
    }

    private static boolean isNotCurrentLoadedProject(String uuid)
    {
        // Skip the current project
        ViewSet loadedViewSet = Global.io().getLoadedViewSetOrNull();
        return loadedViewSet == null || !Objects.equals(loadedViewSet.getUUID().toString(), uuid);
    }

    private static void warnConcurrentCleanup()
    {
        LOG.warn("Another cache cleanup process is already running.");
    }

    private static @NotNull Map<String, Collection<File>> getCleanableCacheProjects()
    {
        Map<String, Collection<File>> cleanableCacheProjects = new HashMap<>(getNumCachedProjects());

        // Build a mapping from project IDs to all cache directories associated with that project.
        // This is necessary since a project might have one cache for a project but not another,
        // but all need to be cleaned up when cleaning down to a size limit.
        for (File directory : getDeleteMethods().keySet())
        {
            for (File projectCacheDir : listFiles(directory))
            {
                // The project cache directory name should be the same regardless of which cache (i.e. preview or fit) is being cleaned.
                String projectID = projectCacheDir.getName();
                // i.e. a list that will contain the fit and preview directories for a given project
                Collection<File> projectDirList = cleanableCacheProjects.computeIfAbsent(
                    // Create the ArrayList if not already in the map.
                    projectID, id -> new ArrayList<>(getCleanableCacheDirectories().size()));

                // Add the current directory to the list
                projectDirList.add(projectCacheDir);
            }
        }
        return cleanableCacheProjects;
    }

    private static @NotNull List<UUID> getRecentUUIDs(int numProjectsToKeep)
    {
        List<String> recentProjects = RecentProjects.getInstance().getRecentProjectFilenames().stream().limit(numProjectsToKeep).collect(Collectors.toList());
        // Load view sets of recent projects to get their UUID.
        List<UUID> recentUUIDs = new ArrayList<>(recentProjects.size());
        for (String recentProject : recentProjects)
        {
            String projectName = recentProject.substring(recentProject.lastIndexOf(File.separator) + 1);
            File vsetFile = new File(recentProject + ".files" + File.separator + projectName + ".vset");

            if (vsetFile.exists()) // Might not exist anymore, in which case it's not considered recent.
            {
                try
                {
                    ViewSet viewSet = ViewSetReaderFromVSET.getInstance().readFromFile(vsetFile).finish();
                    recentUUIDs.add(viewSet.getUUID());
                }
                catch (IOException e)
                {
                    LOG.error("Failed to open project directory", e);
                }
            }

        }
        return recentUUIDs;
    }

    /**
     *
     * @param directory       The current directory whose size is being evaluated.
     * @param newProjectSizes Will be populated with updated individual project cache sizes.
     * @param projectID       The name of project whose cache size is being calculated.
     * @return The total size of the cache over all projects.
     */
    private long getDirectorySize(@NotNull File directory, @NotNull Map<String, Long> newProjectSizes, @Nullable String projectID)
    {
        if (!Objects.equals(Thread.currentThread(), cacheSizeCalcThread))
        {
            throw new IllegalStateException("Thread is no longer the current cache size thread; terminating.");
        }

        long length = 0;
        File[] files = directory.listFiles();
        if (files != null)
        {
            for (File file : files)
            {
                if (file.isFile())
                {
                    length += file.length();
                    newProjectSizes.put(projectID, ((newProjectSizes.get(projectID) == null) ? 0 : newProjectSizes.get(projectID)) + file.length());
                }
                else
                {
                    length += getDirectorySize(file, newProjectSizes, Objects.requireNonNullElse(projectID, file.getName()));
                }
            }
        }
        LOG.debug("Directory size for {}: {}", directory, length);
        return length;
    }

    @Override
    public final void requestCacheSizeRefresh()
    {
        requestCacheSizeRefresh(null, null, true);
    }

    @Override
    public final void requestCacheSizeRefresh(boolean forceNewRefresh)
    {
        requestCacheSizeRefresh(null, null, forceNewRefresh);
    }

    /**
     * Requests that the cache size be recalculated.
     * If (and only if) the cache size is updated to a different value
     * (from this invocation or a parallel running invocation of the same method),
     * then the specified cache size callback will be invoked once and only once with the updated value.
     * If a request is already running when this method is invoked,
     * another request will not be started but the additional callback will instead be attached to the
     * already-running request and invoked if that request yields a different value than the current one.
     * If invoked, the callback will always be invoked from the JavaFX Application Thread.
     *
     * @param cacheSizeChangeCallback Runs only if the cache size changed.
     * @param onCompleteCallback Called after the cache sizes have been fully posted (whether or not they changed).
     *                           Will also be called on termination of a failed cache size calculation.
     *                           May run on a separate thread (i.e. the JavaFX thread).
     * @param forceNewRefresh Whether to force another refresh if a scan is already in progress
     */
    private void requestCacheSizeRefresh(
        @Nullable DoubleConsumer cacheSizeChangeCallback, @Nullable Runnable onCompleteCallback,
        boolean forceNewRefresh)
    {
        synchronized (cacheSizeCalcThreadLock)
        {
            if (cacheSizeChangeCallback != null)
            {
                addCacheSizeChangeCallback(cacheSizeChangeCallback);
            }

            if (cacheSizeCalcThread != null) // only want one thread running at a time.
            {
                if (forceNewRefresh)
                {
                    // If another thread is running and we need to force a refresh (i.e. as part of a cache cleanup routine)
                    // then add a callback to wait until the current thread is done and then try again.
                    // If on the next attempt it's once again blocked by a concurrent thread,
                    // we can conclude that the start of calculation thread was preceded by this request (due to the synchronized block)
                    // and thus don't need to try another time.
                    cacheSizeCalcCompleteCallbacks.add(() ->
                        requestCacheSizeRefresh(cacheSizeChangeCallback, onCompleteCallback, false));
                }
                else if (onCompleteCallback != null)
                {
                    // If no reattempt is being forced, just add the callback for the currently active thread.
                    cacheSizeCalcCompleteCallbacks.add(onCompleteCallback);
                }
            }
            else
            {
                // Only add the cache size callback once we know that this request is going to actually be fulfilled.
                // (otherwise it would have been forwarded to the reattempt if requested)
                if (onCompleteCallback != null)
                {
                    cacheSizeCalcCompleteCallbacks.add(onCompleteCallback);
                }

                setCacheSizeCalcInProgress(true);
                Thread newThread = new Thread(() ->
                {
                    // Default values in case of failure.
                    long newCacheSize = -1;
                    Map<String, Long> newProjectSizes = Map.of();

                    try
                    {
                        newProjectSizes = new HashMap<>(getNumCachedProjects());

                        // Refresh the cache size.  This takes a while.
                        newCacheSize = calcCacheSize(newProjectSizes);
                    }
                    catch (RuntimeException e)
                    {
                        LOG.error("Error calculating cache size", e);
                        // Reset to default values so that we don't continue with the impression that stale cache values are current.
                    }
                    finally
                    {
                        saveCacheSize(newCacheSize);

                        // Implementation-provided cache size mutator
                        updateCacheSize(newCacheSize, newProjectSizes);
                    }
                }, "Cache Size Calculation");

                cacheSizeCalcThread = newThread;
                newThread.start();
            }

            // If cache size calc thread is already running, then it should eventually trigger the listener registered above.
        }
    }

    private static void saveCacheSize(long newCacheSize)
    {
        try
        {
            CACHE_SIZE_FILE.getParentFile().mkdirs();
            Files.writeString(CACHE_SIZE_FILE.toPath(), Long.toString(newCacheSize));
        }
        catch (IOException e)
        {
            LOG.error("Failed to save cache size: {}", CACHE_SIZE_FILE, e);
        }
    }

    protected static long loadCacheSize()
    {
        try
        {
            long cacheSize = Long.parseLong(Files.readString(CACHE_SIZE_FILE.toPath()));
            return cacheSize >= 0 ? cacheSize : -1;
        }
        catch (NoSuchFileException e)
        {
            LOG.info("No prior cache size file: {}", CACHE_SIZE_FILE, e);
            return -1;
        }
        catch (IOException | NumberFormatException e)
        {
            LOG.error("Failed to load cache size: {}", CACHE_SIZE_FILE, e);
            return -1;
        }
    }

    /**
     *
     * @param postNewCacheSizes Handles actually posting the new cache size and individual project sizes,
     *                          guaranteed to be invoked from a synchronized context.
     */
    protected final void synchronizedCacheSizeCalcComplete(@NotNull Runnable postNewCacheSizes)
    {
        // Dummy initialization so that we can have finishCacheSizeCalc() in the same synchronized block.
        // Default value should never be needed unless finishCacheSizeCalc throws due to a programming logic error.
        Collection<Runnable> currentCompleteCallbacks = Collections.emptyList();
        try
        {
            // prevent race condition if another call to requestCacheSizeRefresh comes in
            // while updating and cleaning up listeners.
            synchronized (cacheSizeCalcThreadLock)
            {
                try
                {
                    // This should trigger any listeners attached to the property.
                    postNewCacheSizes.run();
                }
                finally
                {
                    currentCompleteCallbacks = finishCacheSizeCalc();
                }
            }
        }
        finally
        {
            fireCacheSizeCalcCompleteCallbacks(currentCompleteCallbacks);
        }
    }

    /**
     *
     * @return The complete callbacks to be fired.
     */
    private @NotNull Collection<Runnable> finishCacheSizeCalc()
    {
        synchronized (cacheSizeCalcThreadLock)
        {
            // Discard any listeners that didn't fire (i.e. if the value didn't change).
            removeAllCacheSizeChangeCallbacks();

            // Detach this batch before allowing another refresh to start.
            @NotNull Collection<Runnable> completeCallbacks = cacheSizeCalcCompleteCallbacks;
            cacheSizeCalcCompleteCallbacks = new ArrayList<>(1);

            // Wait until the update is fully processed before allowing another refresh.
            cacheSizeCalcThread = null;
            setCacheSizeCalcInProgress(false);
            return completeCallbacks;
        }
    }

    private static void fireCacheSizeCalcCompleteCallbacks(@NotNull Iterable<Runnable> completeCallbacks)
    {
        for (Runnable callback : completeCallbacks)
        {
            try
            {
                callback.run();
            }
            catch (RuntimeException e)
            {
                LOG.error("Exception thrown by cache size completion callback", e);
            }
        }
    }

    /**
     *
     * @param newProjectSizes Will be populated with updated individual project cache sizes.
     * @return The total size of the cache over all projects.
     */
    private long calcCacheSize(@NotNull Map<String, Long> newProjectSizes)
    {
        // Calculates both the total cache size as well as individual project sizes.
        return getCleanableCacheDirectories().stream()
            .mapToLong(dir -> getDirectorySize(dir, newProjectSizes, null))
            .sum();
    }

    /**
     * Gets the most cached projects in each cache (i.e. preview, fit).
     * Typically, each cache will have the same projects (or one might have a subset of the other).
     * Theoretically, it is possible that each cache has unique projects, in which case the total
     * after combining would be greater than what this method returns.
     * The intention is that this is to be used as an upper bound for the number of projects in an individual cache,
     * and will typically be close to, if not equal to, the number of projects in all caches combined.
     *
     * @return
     */
    protected static int getNumCachedProjects()
    {
        return getCleanableCacheDirectories().stream()
            .mapToInt(dir -> dir.exists() ? listFiles(dir).length : 0)
            .max().orElse(0);
    }

    protected static boolean checkOldFilesExist()
    {
        Collection<File> cacheFiles = getCleanableCacheDirectories().stream()
            .flatMap(dir -> dir.exists() ? Arrays.stream(listFiles(dir)) : Stream.of())
            .collect(Collectors.toList());

        Instant limit = LocalDateTime.now().minusDays(Global.state().getSettingsModel().getInt("fileAgeLimit"))
            .atZone(ZoneId.systemDefault()).toInstant();
        for (File dir : cacheFiles)
        {
            try
            {
                Instant lastAccess = Files.getLastModifiedTime(dir.toPath()).toInstant();
                if (lastAccess.isBefore(limit))
                {
                    return true;
                }
            }
            catch (IOException | RuntimeException e)
            {
                LOG.error("Error while finding cache file for cleanup", e);
            }
        }
        return false;
    }
}
