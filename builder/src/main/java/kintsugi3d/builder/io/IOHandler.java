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
import kintsugi3d.builder.fit.settings.ExportSettings;
import kintsugi3d.builder.io.events.ProjectLoadedListener;
import kintsugi3d.builder.io.events.ProjectProcessedListener;
import kintsugi3d.builder.io.metashape.MetashapeModel;
import kintsugi3d.builder.rendering.ReadonlyImageBasedRenderable;
import kintsugi3d.builder.state.shader.ShaderInfo;
import kintsugi3d.builder.util.events.EventListeners;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.geometry.ReadonlyVertexGeometry;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.util.EncodableColorImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.function.Consumer;

public interface IOHandler
{
    @Nullable ViewSet getLoadedViewSet();
    @Nullable ReadonlyVertexGeometry getLoadedGeometry();


    boolean isRenderableLoaded();
    @Nullable ReadonlyImageBasedRenderable<?> tryGetMainRenderable();
    ReadonlyImageBasedRenderable<? extends Context<?>> getRenderableForShader(ShaderInfo shader);

    EventListeners<ProjectLoadedListener> projectLoadedListeners();
    EventListeners<ProjectProcessedListener> projectProcessedListeners();

    /**
     * Must NOT be called on the rendering thread or deadlock will result while generating preview images.
     * @param internalName
     * @param vsetFile
     * @param supportingFilesDirectory
     * @param loadOptions
     * @param progressMonitor
     */
    void loadFromVSETFile(
        String internalName, @NotNull File vsetFile, File supportingFilesDirectory,
        @NotNull ReadonlyLoadOptionsModel loadOptions, @NotNull ProgressMonitor progressMonitor)
        throws Exception;

    /**
     * Must NOT be called on the rendering thread or deadlock will result while generating preview images.
     * @param internalName
     * @param camerasFile
     * @param viewSetLoadOptions
     * @param imageLoadOptions
     * @param progressMonitor
     */
    void loadFromLooseFiles(
        @Nullable File newProjectFile, String internalName, @NotNull File camerasFile, @NotNull ViewSetLoadOptions viewSetLoadOptions,
        @NotNull ReadonlyLoadOptionsModel imageLoadOptions, @NotNull ProgressMonitor progressMonitor)
        throws Exception;

    /**
     * Must NOT be called on the rendering thread or deadlock will result while generating preview images.
     * @param newProjectFile
     * @param model
     * @param loadOptionsModel
     * @param progressMonitor
     */
    void loadFromMetashapeModel(
        File newProjectFile, @NotNull MetashapeModel model, @NotNull ReadonlyLoadOptionsModel loadOptionsModel,
        @NotNull ProgressMonitor progressMonitor)
        throws Exception;

    @Nullable EncodableColorImage loadEnvironmentMap(File environmentMapFile) throws FileNotFoundException;
    void loadBackplate(File backplateFile) throws FileNotFoundException;

    void saveToVSETFile(File vsetFile) throws IOException;

    /**
     *
     * @param materialDirectory
     * @param finishedCallback No guarantees are made about which thread the callback will run on.
     */
    void saveAllMaterialFiles(@NotNull File materialDirectory, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback);

    /**
     *
     * @param outputDirectory
     * @param settings
     * @param progressMonitor
     * @param finishedCallback If called from the rendering thread, the callback will be synchronous.
     *                         If called from a non-rendering thread, the callback will be asynchronous.
     * @param errorCallback    If called from a non-rendering thread, this callback will be invoked if an exception is thrown.
     *                         It will typically not be invoked if called from the rendering thread since exceptions will be thrown directly.
     * @throws IOException
     */
    void saveGLTF(@NotNull File outputDirectory, @NotNull ExportSettings settings,
                  @NotNull ProgressMonitor progressMonitor, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
        throws IOException;

    /**
     *
     * @param finishedCallback Whether or not a project needs to be unloaded, will run once the unload process has finished.
     *                         This callback is the point at which it is safe to start loading another project again without a race condition.
     *                         The one exception to this rule is that UI elements may still update after the callable has run,
     *                         but the request to update them will have been submitted so it should usually be fine with FIFO sequencing.
     * @param errorCallback Invoked if an exception is thrown.
     */
    void unload(@NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback);
}
