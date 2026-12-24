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

package kintsugi3d.builder.io;

import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.io.events.*;
import kintsugi3d.builder.io.metashape.MetashapeModel;
import kintsugi3d.builder.rendering.ReadonlyImageBasedRenderable;
import kintsugi3d.builder.state.shader.ShaderInfo;
import kintsugi3d.builder.util.events.EventListeners;
import kintsugi3d.gl.geometry.ReadonlyVertexGeometry;
import kintsugi3d.gl.interactive.DefaultProgressMonitor;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.util.EncodableColorImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public interface IO
{
    void initialize(IOHandler handler);

    boolean isInitialized();
    boolean hasLoadedRenderable();

    ReadonlyLoadOptionsModel getLoadOptionsModel();

    EventListeners<ProjectOpenedListener> projectOpenedListeners();
    EventListeners<ProjectSavedListener> projectSavedListeners();
    EventListeners<ProjectLoadedListener> projectLoadedListeners();
    EventListeners<ProjectProcessedListener> projectProcessedListeners();
    EventListeners<ProjectClosedListener> projectClosedListeners();

    boolean isProjectOpen();
    @Nullable File getViewSetFile();
    @Nullable File getProjectFile();

    private @NotNull File validateProjectFile()
    {
        return Objects.requireNonNull(getProjectFile(), "No project is open.");
    }

    default boolean isProjectProcessed()
    {
        if (hasLoadedRenderable())
        {
            ReadonlyImageBasedRenderable<?> mainRenderable = getMainRenderable();
            return mainRenderable != null && mainRenderable.getResources().hasProcessedWeightMaps();
        }
        else
        {
            return false;
        }
    }

    @Nullable ViewSet getLoadedViewSetOrNull();

    default @NotNull ViewSet getLoadedViewSet()
    {
        return Objects.requireNonNull(getLoadedViewSetOrNull(), "No project loaded.");
    }

    @Nullable ReadonlyVertexGeometry getLoadedGeometry();
    @Nullable ReadonlyImageBasedRenderable<?> getMainRenderable();
    ReadonlyImageBasedRenderable<?> getRenderableForShader(ShaderInfo shader);

    default void requestLoadFromLooseFiles(File newProjectFile, File camerasFile, @NotNull ViewSetLoadOptions viewSetLoadOptions)
    {
        requestLoadFromLooseFiles(newProjectFile, camerasFile.getPath(), camerasFile, viewSetLoadOptions);
    }

    default void requestLoadFromLooseFiles(
        File newProjectFile, File camerasFile, @NotNull ViewSetLoadOptions viewSetLoadOptions,
        @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        requestLoadFromLooseFiles(newProjectFile, camerasFile.getPath(), camerasFile, viewSetLoadOptions, finishedCallback, errorCallback);
    }

    default void requestLoadFromLooseFiles(File newProjectFile, String internalName, @NotNull File camerasFile, @NotNull ViewSetLoadOptions viewSetLoadOptions)
    {
        requestLoadFromLooseFiles(newProjectFile, internalName, camerasFile, viewSetLoadOptions, () -> {}, e -> {});
    }

    /**
     * Callback overloads report completion after loading, or failure (including cancellation or a blocked request).
     * Callbacks must be non-null and may run on any thread. Exceptions thrown by callbacks are logged.
     */
    void requestLoadFromLooseFiles(File newProjectFile, String internalName, File camerasFile, ViewSetLoadOptions viewSetLoadOptions,
        @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback);

    void requestHotSwapLooseFiles(String internalName, File camerasFile, ViewSetLoadOptions viewSetLoadOptions);

    /**
     * Callback overloads report completion after loading, or failure (including cancellation or a blocked request).
     * Callbacks must be non-null and may run on any thread. Exceptions thrown by callbacks are logged.
     */
    void requestHotSwapLooseFiles(String internalName, File camerasFile, ViewSetLoadOptions viewSetLoadOptions,
        Runnable finishedCallback, Consumer<Throwable> errorCallback);

    void requestLoadFromMetashapeModel(File newProjectFile, MetashapeModel model);

    /**
     * Callback overloads report completion after loading, or failure (including cancellation or a blocked request).
     * Callbacks must be non-null and may run on any thread. Exceptions thrown by callbacks are logged.
     */
    void requestLoadFromMetashapeModel(File newProjectFile, MetashapeModel model,
        @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback);

    void requestLoadExistingProject(File projectFile);

    /**
     * Callback overloads report completion after loading, or failure (including cancellation or a blocked request).
     * Callbacks must be non-null and may run on any thread. Exceptions thrown by callbacks are logged.
     */
    void requestLoadExistingProject(File projectFile, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback);

    File getViewSetFileForProject(File projectFile) throws IOException;

    /**
     * Callback overloads report completion after loading, or failure (including cancellation or a blocked request).
     * Callbacks must be non-null and may run on any thread. Exceptions thrown by callbacks are logged.
     */
    void recalibrateLightIntensity(Runnable finishedCallback, Consumer<Throwable> errorCallback);

    void awaitRecalibrateLightIntensity();

    /**
     * Saves the project, including textures and glTF model.  If the project file is not a .vset, the .vset will be created in a supporting files directory.
     * On return, even if the textures and basis materials have been saved yet
     * (which can happen asynchronously if invoked on a non-rendering thread),
     * the project itself (including the view set) should be fully written out to disk.
     * @param projectFile The file path for the project.
     * @param finishedCallback Called after basis materials and textures have finished saving
     *                         which maybe asynchronous since this requires GPU access.
     *                         If called from the rendering thread, the callback will be synchronous.
     *                         If called from a non-rendering thread, the callback may be synchronous or asynchronous.
     *                         depending on whether a rendering thread operation is required.
     * @param errorCallback    If called from a non-rendering thread, this callback may be invoked if an exception is thrown asynchronously.
     *                         It will typically not be invoked if called from the rendering thread since exceptions will be thrown directly.
     * @throws IOException On synchronous IO operations that fail.
     * If called from the rendering thread, all IO operations should be synchronous.
     * If called from a non-rendering thread, exceptions may be synchronous (throwing from this method) or asynchronous (invoking the error callback).
     */
    void saveProject(
        @NotNull File projectFile, @NotNull ProgressMonitor progressMonitor, @NotNull Runnable finishedCallback,
        @NotNull Consumer<Throwable> errorCallback)
        throws IOException;

    /**
     * Saves the project, including textures and glTF model.
     * If the project file is not a .vset, the .vset will be created in a supporting files directory.
     * If this method is called from the rendering thread, it will complete synchronously.
     * Otherwise, it will try to complete asynchronously, but no exception will be thrown if it cannot complete synchronously.
     * On return, even if the textures and basis materials have been saved yet
     * (which can happen asynchronously if invoked on a non-rendering thread),
     * the project itself (including the view set) should be fully written out to disk.
     * @param projectFile The file path for the project.
     * @throws IOException On synchronous IO operations that fail.
     * If called from the rendering thread, all IO operations should be synchronous.
     * If called from a non-rendering thread, exceptions may be synchronous (throwing from this method) or asynchronous (silent failure).
     */
    default void saveProjectQuiet(@NotNull File projectFile) throws IOException
    {
        saveProject(projectFile, new DefaultProgressMonitor(), () -> {},e -> {});
    }

    /**
     * Saves the project, including textures and glTF model, using the current loaded project filename.
     * If the project file is not a .vset, the .vset will be created in a supporting files directory.
     * If this method is called from the rendering thread, it will complete synchronously.
     * If called from a non-rendering thread and/or is unable to complete synchronously, it will throw an IOException.
     * @param projectFile The file path for the project.
     * @throws IOException On all IO operations that fail, or if the save was not able to complete synchronously.
     */
    default void saveProjectSynchronous(@NotNull File projectFile, @NotNull ProgressMonitor progressMonitor) throws IOException
    {
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>();

        // Save project to avoid inconsistencies.
        // Will complete synchronously since we're on the rendering thread.
        saveProject(projectFile, progressMonitor,
            () -> finished.compareAndSet(false, true),
            e -> error.compareAndSet(null, e)
        );

        Throwable throwable = error.get();
        if (throwable instanceof IOException)
        {
            throw (IOException) throwable;
        }
        else if (throwable instanceof RuntimeException)
        {
            //noinspection ProhibitedExceptionThrown
            throw (RuntimeException) throwable;
        }
        else if (throwable instanceof Error)
        {
            //noinspection ProhibitedExceptionThrown
            throw (Error) throwable;
        }
        else if (throwable != null)
        {
            throw new IOException("An error occurred while saving the project.", throwable);
        }
        else if (!finished.get())
        {
            throw new IOException("Project save did not complete synchronously.");
        }
    }

    /**
     * Saves the project, including textures and glTF model, using the current loaded project filename.
     * If the project file is not a .vset, the .vset will be created in a supporting files directory.
     * On return, even if the textures and basis materials have been saved yet
     * (which can happen asynchronously if invoked on a non-rendering thread),
     * the project itself (including the view set) should be fully written out to disk.
     * @param progressMonitor
     * @param finishedCallback Called after basis materials and textures have finished saving
     *                         which maybe asynchronous since this requires GPU access.
     *                         If called from the rendering thread, the callback will be synchronous.
     *                         If called from a non-rendering thread, the callback may be synchronous or asynchronous.
     *                         depending on whether a rendering thread operation is required.
     * @param errorCallback    If called from a non-rendering thread, this callback may be invoked if an exception is thrown asynchronously.
     *                         It will typically not be invoked if called from the rendering thread since exceptions will be thrown directly.
     * @throws IOException On synchronous IO operations that fail.
     * If called from the rendering thread, all IO operations should be synchronous.
     * If called from a non-rendering thread, exceptions may be synchronous (throwing from this method) or asynchronous (invoking the error callback).
     */
    default void saveProject(
        @NotNull ProgressMonitor progressMonitor, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
        throws IOException
    {
        saveProject(validateProjectFile(), progressMonitor, finishedCallback, errorCallback);
    }

    /**
     * Saves the project, including textures and glTF model, using the current loaded project filename.
     * If the project file is not a .vset, the .vset will be created in a supporting files directory.
     * On return, even if the textures and basis materials have been saved yet
     * (which can happen asynchronously if invoked on a non-rendering thread),
     * the project itself (including the view set) should be fully written out to disk.
     * @throws IOException On synchronous IO operations that fail.
     * If called from the rendering thread, all IO operations should be synchronous.
     * If called from a non-rendering thread, exceptions may be synchronous (throwing from this method) or asynchronous (silent failure).
     */
    default void saveProjectQuiet() throws IOException
    {
        saveProjectQuiet(validateProjectFile());
    }

    /**
     * Saves the project, including textures and glTF model, using the current loaded project filename.
     * If the project file is not a .vset, the .vset will be created in a supporting files directory.
     * If this method is called from the rendering thread, it will complete synchronously.
     * If called from a non-rendering thread and/or is unable to complete synchronously, it will throw an IOException.
     * @param progressMonitor
     * @throws IOException On all IO operations that fail, or if the save was not able to complete synchronously.
     */
    default void saveProjectSynchronous(@NotNull ProgressMonitor progressMonitor) throws IOException
    {
        saveProjectSynchronous(validateProjectFile(), progressMonitor);
    }

    /**
     * Saves the project, including textures and glTF model, using the current loaded project filename.
     * If the project file is not a .vset, the .vset will be created in a supporting files directory.
     * If this method is called from the rendering thread, it will complete synchronously.
     * If called from a non-rendering thread and/or is unable to complete synchronously, it will throw an IOException.
     * @throws IOException On all IO operations that fail, or if the save was not able to complete synchronously.
     */
    default void saveProjectSynchronous() throws IOException
    {
        saveProjectSynchronous(validateProjectFile(), new DefaultProgressMonitor());
    }

    @Nullable EncodableColorImage loadEnvironmentMap(File environmentMapFile) throws FileNotFoundException;
    void loadBackplate(File backplateFile) throws FileNotFoundException;

    void requestCloseProject();

    /**
     * Callback overloads report completion after loading, or failure (including cancellation or a blocked request).
     * Callbacks must be non-null and may run on any thread. Exceptions thrown by callbacks are logged.
     */
    void requestCloseProject(Runnable finishedCallback, Consumer<Throwable> errorCallback);
}
