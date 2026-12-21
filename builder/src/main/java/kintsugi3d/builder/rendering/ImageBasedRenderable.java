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

package kintsugi3d.builder.rendering;

import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.fit.settings.ExportSettings;
import kintsugi3d.builder.resources.DynamicResourceManager;
import kintsugi3d.builder.resources.project.GraphicsResourcesImageSpace;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.InteractiveRenderableResource;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.ShaderBasedRenderable;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;

/**
 * Interface for the implementation of the actual image-based rendering / relighting technique.
 * @param <ContextType> The type of the graphics context that this implementation uses.
 */
public interface ImageBasedRenderable<ContextType extends Context<ContextType>>
    extends InteractiveRenderableResource<ContextType>, ReadonlyImageBasedRenderable<ContextType>, ShaderBasedRenderable<ContextType>
{
    @Override
    @NotNull
    ViewSet getViewSet();

    @Override
    SceneModel getSceneModel();

    @Override
    GraphicsResourcesImageSpace<ContextType> getResources();

    /**
     * Gets the scene resource manager (handles environment map, backplate, tonemapping, etc.)
     * @return The scene resource manager
     */
    DynamicResourceManager getDynamicResourceManager();

    /**
     *
     * @param outputDirectory
     * @param settings
     * @param progressMonitor
     * @param finishedCallback If called from the rendering thread, the callback will be synchronous.
     *                         If called from a non-rendering thread, the callback will be asynchronous.
     * @param errorCallback    If called from a non-rendering thread, this callback will be invoked if an exception is throw.
     *                         It will typically not be invoked if called from the rendering thread since exceptions will be thrown directly.
     * @throws IOException
     */
    @Override
    default void saveGLTF(
        @NotNull File outputDirectory, @NotNull ExportSettings settings,
        @NotNull ProgressMonitor progressMonitor, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
        throws IOException
    {
        saveGLTF(outputDirectory, "model.glb", settings, progressMonitor, finishedCallback, errorCallback);
    }
}
