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

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.fit.settings.ExportSettings;
import kintsugi3d.builder.rendering.ImageBasedGraphicsRequest;
import kintsugi3d.builder.rendering.ReadonlyImageBasedRenderable;
import kintsugi3d.builder.state.settings.ReadonlyGeneralSettingsModel;
import kintsugi3d.builder.util.Kintsugi3DViewerLauncher;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.ProgressMonitor;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

public class ExportTexturesRequest implements ImageBasedGraphicsRequest
{
    private final File exportLocationFile;
    private final ExportSettings settings;
    private final Runnable callback;

    public ExportTexturesRequest(File exportLocationFile, ExportSettings settings, Runnable callback)
    {
        this.exportLocationFile = exportLocationFile;
        this.settings = settings;
        this.callback = callback;
    }

    public ExportTexturesRequest(File exportLocationFile, Runnable callback)
    {
        this(exportLocationFile, getExportSettingsFromProject(), callback);
    }

    private static @NotNull ExportSettings getExportSettingsFromProject()
    {
        ReadonlyGeneralSettingsModel projectSettings = Global.io().getLoadedViewSet().getProjectSettings();

        ExportSettings exportSettings = new ExportSettings();

        // Settings that are not managed by project
        exportSettings.setShouldSaveTextures(true);
        exportSettings.setShouldAppendModelNameToTextures(true); // Give textures better filenames for export

        // Settings affected by modal and stored in project
        ExportType exportType = projectSettings.get("exportType", ExportType.class);
        exportSettings.setExporterFactory(exportType.getFactory());
        exportSettings.setShouldGenerateLowResTextures( // Only applies if glTF is selected.
            exportType == ExportType.GLTF && projectSettings.getBoolean("exportLODEnabled"));
        exportSettings.setMinimumTextureResolution(projectSettings.getInt("minimumLODSize"));
        exportSettings.setShouldOpenViewerOnceComplete( // Only applies if glTF is selected.
            exportType == ExportType.GLTF && projectSettings.getBoolean("openViewerOnExportComplete"));
        exportSettings.setTextureFormat(projectSettings.get("textureFormat", String.class));

        return exportSettings;
    }

    @Override
    public final <ContextType extends Context<ContextType>> void executeRequest(
        @NotNull ReadonlyImageBasedRenderable<ContextType> renderable, @NotNull ProgressMonitor monitor)
        throws IOException
    {
        // Includes textures is shouldSaveTextures is true
        renderable.saveGLTF(
            Objects.requireNonNull(exportLocationFile.getParentFile(), "Export location must be an absolute file path."),
            exportLocationFile.getName(), settings, this::onSaveComplete, e -> {}, monitor);
    }

    private void onSaveComplete()
    {
        if (settings.shouldOpenViewerOnceComplete())
        {
            try
            {
                Kintsugi3DViewerLauncher.launchViewer(exportLocationFile);
            }
            catch (IOException|RuntimeException e)
            {
                Global.state().getProjectModel().error("Error launching Kintsugi 3D Viewer", e);
            }
        }
        callback.run();
    }
}
