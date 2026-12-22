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

import kintsugi3d.builder.core.viewset.ReadonlyViewSet;
import kintsugi3d.builder.fit.settings.ExportSettings;
import kintsugi3d.builder.resources.project.ReadonlyGraphicsResourcesImageSpace;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.SubdivisionRenderable;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public interface ReadonlyImageBasedRenderable<ContextType extends Context<ContextType>>
    extends ViewportRenderable<ContextType>, SubdivisionRenderable<ContextType>
{
    /**
     * Gets the view set for the currently loaded object.
     *
     * @return The view set.
     */
    @NotNull ReadonlyViewSet getViewSet();

    /**
     * Gets the resources used by this project instance.
     * These resources can be used to accomplish other shading tasks other than the built-in image-based renderer.
     * The resources are automatically destroyed when this implementation closes.
     * @return The project resources.
     */
    @Override
    ReadonlyGraphicsResourcesImageSpace<ContextType> getResources();

    /**
     * Gets the scene model (object, camera, and lights)
     * Upon modifying the object, camera, or lights models,
     * subsequent changes to the model will be reflected in the behavior of this implementation.
     *
     * @return The scene model.
     */
    ReadonlySceneModel getSceneModel();

    /**
     * Gets the ID of the project instance.
     *
     * @return
     */
    String getInternalName();

    /**
     * Saves the glTF file.
     * Various export settings are available, including the ability to toggle whether textures are saved automatically.
     * Typically, there are three scenarios in which this might be called.<br><br>
     * 1) When specular fit / process textures finishes, export the glTF model so that it can be previewed in Kintsugi 3D Viewer.
     * In this scenario, typically it should be configured to not re-export the textures
     * since the specular fit process saves textures automatically as it processes them.<br><br>
     * 2) When the project is saved, similarly export the glTF model so that it can be previewed in Kintsugi 3D Viewer.
     * In this scenario, texture saving should be the responsibility of the code module that also handles loading
     * so that projects can successfully find the texture files.
     * Ideally this matches the texture filenames specified in the glTF model
     * so that the Kintsugi 3D Viewer can load them successfully --
     * but this is a lower priority than ensuring that Kintsugi 3D Builder projects open correctly.<br><br>
     * 3) When exporting the project, save the glTF model for use in Kintsugi 3D Viewer, Sketchfab, etc.
     * This is the one scenario in which the glTF model export should also handle texture export --
     * since the primary purpose is for transmission to Kintsugi 3D Viewer, Sketchfab and so on,
     * so it is critical that the textures can be found by the glTF model
     * (more so than the convenience feature of opening in Kintsugi 3D Viewer;
     * this is the primary export mechanism and must work correctly.)
     * This also the only scenario in which exporting LODs is relevant since they aren't really needed
     * or desirable for the Kintsugi 3D Viewer preview, or used by Builder itself.
     *
     * @param outputDirectory
     * @param settings
     * @param progressMonitor
     * @param finishedCallback Always runs when the save is complete.  This may be synchronous or asynchronous.
     *                         If called from the rendering thread, the callback will be synchronous.
     *                         If called from a non-rendering thread, the callback may be synchronous or asynchronous.
     *                         depending on whether a rendering thread operation is required.
     * @param errorCallback    If called from a non-rendering thread, this callback may be invoked if an exception is thrown asynchronously.
     *                         It will typically not be invoked if called from the rendering thread since exceptions will be thrown directly.
     * @throws IOException On synchronous IO operations that fail.
     * If called from the rendering thread, all IO operations should be synchronous.
     * If called from a non-rendering thread, exceptions may be synchronous (throwing from this method) or asynchronous (invoking the error callback).
     */
    void saveGLTF(
        File outputDirectory, ExportSettings settings,
        @NotNull ProgressMonitor progressMonitor, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
        throws IOException;

    /**
     * Saves the glTF file with a custom filename.
     * Various export settings are available, including the ability to toggle whether textures are saved automatically.
     * Typically, there are three scenarios in which this might be called.<br><br>
     * 1) When specular fit / process textures finishes, export the glTF model so that it can be previewed in Kintsugi 3D Viewer.
     * In this scenario, typically it should be configured to not re-export the textures
     * since the specular fit process saves textures automatically as it processes them.<br><br>
     * 2) When the project is saved, similarly export the glTF model so that it can be previewed in Kintsugi 3D Viewer.
     * In this scenario, texture saving should be the responsibility of the code module that also handles loading
     * so that projects can successfully find the texture files.
     * Ideally this matches the texture filenames specified in the glTF model
     * so that the Kintsugi 3D Viewer can load them successfully --
     * but this is a lower priority than ensuring that Kintsugi 3D Builder projects open correctly.<br><br>
     * 3) When exporting the project, save the glTF model for use in Kintsugi 3D Viewer, Sketchfab, etc.
     * This is the one scenario in which the glTF model export should also handle texture export --
     * since the primary purpose is for transmission to Kintsugi 3D Viewer, Sketchfab and so on,
     * so it is critical that the textures can be found by the glTF model
     * (more so than the convenience feature of opening in Kintsugi 3D Viewer;
     * this is the primary export mechanism and must work correctly.)
     * This also the only scenario in which exporting LODs is relevant since they aren't really needed
     * or desirable for the Kintsugi 3D Viewer preview, or used by Builder itself.
     *
     * @param outputDirectory
     * @param filename
     * @param settings
     * @param progressMonitor
     * @param finishedCallback Always runs when the save is complete.  This may be synchronous or asynchronous.
     *                         If called from the rendering thread, the callback will be synchronous.
     *                         If called from a non-rendering thread, the callback may be synchronous or asynchronous.
     *                         depending on whether a rendering thread operation is required.
     * @param errorCallback    If called from a non-rendering thread, this callback may be invoked if an exception is thrown asynchronously.
     *                         It will typically not be invoked if called from the rendering thread since exceptions will be thrown directly.
     * @throws IOException On synchronous IO operations that fail.
     * If called from the rendering thread, all IO operations should be synchronous.
     * If called from a non-rendering thread, exceptions may be synchronous (throwing from this method) or asynchronous (invoking the error callback).
     */
    void saveGLTF(
        @NotNull File outputDirectory, @NotNull String filename, @NotNull ExportSettings settings,
        @NotNull ProgressMonitor progressMonitor, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
        throws IOException;

    /**
     * Saves the glTF file.
     * Various export settings are available, including the ability to toggle whether textures are saved automatically.
     * Typically, there are three scenarios in which this might be called.<br><br>
     * 1) When specular fit / process textures finishes, export the glTF model so that it can be previewed in Kintsugi 3D Viewer.
     * In this scenario, typically it should be configured to not re-export the textures
     * since the specular fit process saves textures automatically as it processes them.<br><br>
     * 2) When the project is saved, similarly export the glTF model so that it can be previewed in Kintsugi 3D Viewer.
     * In this scenario, texture saving should be the responsibility of the code module that also handles loading
     * so that projects can successfully find the texture files.
     * Ideally this matches the texture filenames specified in the glTF model
     * so that the Kintsugi 3D Viewer can load them successfully --
     * but this is a lower priority than ensuring that Kintsugi 3D Builder projects open correctly.<br><br>
     * 3) When exporting the project, save the glTF model for use in Kintsugi 3D Viewer, Sketchfab, etc.
     * This is the one scenario in which the glTF model export should also handle texture export --
     * since the primary purpose is for transmission to Kintsugi 3D Viewer, Sketchfab and so on,
     * so it is critical that the textures can be found by the glTF model
     * (more so than the convenience feature of opening in Kintsugi 3D Viewer;
     * this is the primary export mechanism and must work correctly.)
     * This also the only scenario in which exporting LODs is relevant since they aren't really needed
     * or desirable for the Kintsugi 3D Viewer preview, or used by Builder itself.
     * <p>
     * This version of the method is synchronous and will fail unless the save can complete synchronously
     * (typically, when invoked from the rendering thread).
     *
     * @param outputDirectory
     * @param settings
     * @param progressMonitor
     * @throws IOException On synchronous IO operations that fail.
     */
    default void saveGLTFSynchronous(
        @NotNull File outputDirectory, @NotNull ExportSettings settings,
        @NotNull ProgressMonitor progressMonitor)
        throws IOException
    {
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>(null);
        saveGLTF(outputDirectory, settings, progressMonitor, () -> finished.set(true), error::set);

        checkAndRethrowIfFailed(finished, error);
    }

    /**
     * Saves the glTF file with a custom filename.
     * Various export settings are available, including the ability to toggle whether textures are saved automatically.
     * Typically, there are three scenarios in which this might be called.<br><br>
     * 1) When specular fit / process textures finishes, export the glTF model so that it can be previewed in Kintsugi 3D Viewer.
     * In this scenario, typically it should be configured to not re-export the textures
     * since the specular fit process saves textures automatically as it processes them.<br><br>
     * 2) When the project is saved, similarly export the glTF model so that it can be previewed in Kintsugi 3D Viewer.
     * In this scenario, texture saving should be the responsibility of the code module that also handles loading
     * so that projects can successfully find the texture files.
     * Ideally this matches the texture filenames specified in the glTF model
     * so that the Kintsugi 3D Viewer can load them successfully --
     * but this is a lower priority than ensuring that Kintsugi 3D Builder projects open correctly.<br><br>
     * 3) When exporting the project, save the glTF model for use in Kintsugi 3D Viewer, Sketchfab, etc.
     * This is the one scenario in which the glTF model export should also handle texture export --
     * since the primary purpose is for transmission to Kintsugi 3D Viewer, Sketchfab and so on,
     * so it is critical that the textures can be found by the glTF model
     * (more so than the convenience feature of opening in Kintsugi 3D Viewer;
     * this is the primary export mechanism and must work correctly.)
     * This also the only scenario in which exporting LODs is relevant since they aren't really needed
     * or desirable for the Kintsugi 3D Viewer preview, or used by Builder itself.
     * <p>
     * This version of the method is synchronous and will fail unless the save can complete synchronously
     * (typically, when invoked from the rendering thread).
     *
     * @param outputDirectory
     * @param filename
     * @param settings
     * @param progressMonitor
     * @throws IOException On synchronous IO operations that fail.
     */
    default void saveGLTFSynchronous(
        @NotNull File outputDirectory, @NotNull String filename, @NotNull ExportSettings settings,
        @NotNull ProgressMonitor progressMonitor)
        throws IOException
    {
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>(null);
        saveGLTF(outputDirectory, filename, settings, progressMonitor, () -> finished.set(true), error::set);

        checkAndRethrowIfFailed(finished, error);
    }

    private static void checkAndRethrowIfFailed(@NotNull AtomicBoolean finished, @NotNull AtomicReference<Throwable> error) throws IOException
    {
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
            throw new IOException("An exception occurred while saving glTF model.", throwable);
        }
        else if (!finished.get())
        {
            throw new IOException("glTF model save did not finish synchronously.");
        }
    }
}
