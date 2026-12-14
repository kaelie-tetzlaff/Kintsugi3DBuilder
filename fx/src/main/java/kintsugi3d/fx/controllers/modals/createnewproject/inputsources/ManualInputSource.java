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

package kintsugi3d.fx.controllers.modals.createnewproject.inputsources;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.io.ViewSetDirectories;
import kintsugi3d.builder.io.ViewSetLoadOptions;
import kintsugi3d.builder.io.ViewSetReaderFromRealityCaptureCSV;
import kintsugi3d.builder.io.imageset.GenericImageSetInfo;
import kintsugi3d.builder.io.imageset.ImageSetInfo;
import kintsugi3d.builder.io.imageset.MetashapeImageSetInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.text.MessageFormat;
import java.util.function.Supplier;

public class ManualInputSource extends NonValidatedInputSourceBase
{
    private File cameraFile;
    private File meshFile;
    private File photosDir;
    private File originalPhotosDir;
    private @Nullable File masksDir;
    private boolean masksEnabled;
    private boolean needsUndistort;

    private boolean hotSwap;

    public ManualInputSource(Supplier<File> specifyProjectFileToSave)
    {
        super(specifyProjectFileToSave);
    }

    public final File getCameraFile()
    {
        return cameraFile;
    }

    public final @NotNull ManualInputSource setCameraFile(File cameraFile)
    {
        this.cameraFile = cameraFile;
        return this;
    }

    public final File getMeshFile()
    {
        return meshFile;
    }

    public final @NotNull ManualInputSource setMeshFile(File meshFile)
    {
        this.meshFile = meshFile;
        return this;
    }

    public final File getPhotosDir()
    {
        return photosDir;
    }

    @Override
    public final @NotNull ManualInputSource overrideFullResImageDirectory(@NotNull File directory)
    {
        // Remember original in case the override is cleared.
        originalPhotosDir = photosDir;
        photosDir = directory;
        return this;
    }

    @Override
    public final @NotNull ManualInputSource clearFullResImageDirectoryOverride()
    {
        // Reset to the directory from before override.
        photosDir = originalPhotosDir;
        return this;
    }

    @Override
    public final @NotNull ValidatedInputSource validate() throws Exception
    {
        return new ValidatedManualInputSource(this);
    }

    private @NotNull ImageSetInfo loadImageSetInfo() throws Exception
    {
        if (cameraFile.getName().endsWith(".xml")) // Agisoft Metashape
        {
            return new MetashapeImageSetInfo(cameraFile, photosDir, getDisabledImages());
        }
        else if (cameraFile.getName().endsWith(".csv")) // RealityCapture
        {
            ViewSetDirectories directories = new ViewSetDirectories();
            directories.setProjectRoot(cameraFile.getParentFile());
            directories.setFullResImageDirectory(photosDir);
            directories.setFullResImagesNeedUndistort(needsUndistort);

            ViewSet viewSet = ViewSetReaderFromRealityCaptureCSV.getInstance()
                .readFromFile(cameraFile, directories)
                .setGeometryFile(meshFile)
                .setMasksDirectory(masksDir)
                .finish();

            return new GenericImageSetInfo(cameraFile.getName(), viewSet);
        }
        else
        {
            throw new IllegalArgumentException(
                MessageFormat.format("File extension not recognized for {0}", cameraFile.getName()));
        }
    }

    public final @NotNull ManualInputSource setNeedsUndistort(boolean needsUndistort)
    {
        this.needsUndistort = needsUndistort;
        return this;
    }

    public final boolean shouldHotSwap()
    {
        return hotSwap;
    }

    public final @NotNull ManualInputSource setHotSwap(boolean hotSwap)
    {
        this.hotSwap = hotSwap;
        return this;
    }

    @Override
    public final File getInitialPhotosDirectory()
    {
        return photosDir != null ? photosDir : cameraFile.getParentFile();
    }

    @Override
    public final boolean areMasksEnabled()
    {
        return masksEnabled;
    }

    @Override
    public final void setMasksEnabled(boolean masksEnabled)
    {
        this.masksEnabled = masksEnabled;
    }

    @Override
    public final @Nullable File getMasksDirectory()
    {
        return masksEnabled ? masksDir : null;
    }

    @Override
    public final File getInitialMasksDirectory()
    {
        return masksDir != null ? masksDir : cameraFile.getParentFile();
    }

    @Override
    public final boolean hasProjectMasks()
    {
        return false;
    }

    @Override
    public final void setMasksDirectory(@Nullable File file)
    {
        // If null, then this implicitly resets to its initial value (also null).
        masksDir = file;
        masksEnabled = true;
    }

    private static class ValidatedManualInputSource extends ValidatedInputSourceBase
    {
        ManualInputSource original;

        ValidatedManualInputSource(@NotNull ManualInputSource original) throws Exception
        {
            super(original, original.loadImageSetInfo());
            this.original = original;
        }

        @Override
        public final boolean confirm()
        {
            if (original.hotSwap)
            {
                Global.io().requestHotSwapLooseFiles(original.cameraFile.getPath(), original.cameraFile, getViewSetLoadOptions());
                return true;
            }
            else
            {
                File projectFileToSave = specifyProjectFileToSave();

                if (projectFileToSave != null)
                {
                    Global.io().requestLoadFromLooseFiles(projectFileToSave, original.cameraFile.getPath(), original.cameraFile, getViewSetLoadOptions());
                    return true;
                }
                else
                {
                    return false;
                }
            }
        }

        private @NotNull ViewSetLoadOptions getViewSetLoadOptions()
        {
            ViewSetLoadOptions loadOptions = new ViewSetLoadOptions();
            loadOptions.getMainDirectories().setProjectRoot(original.cameraFile.getParentFile());
            loadOptions.setGeometryFile(original.meshFile);
            loadOptions.setMasksDirectory(original.masksDir);
            loadOptions.getMainDirectories().setFullResImageDirectory(original.photosDir);
            loadOptions.getMainDirectories().setFullResImagesNeedUndistort(original.needsUndistort);
            loadOptions.setOrientationViewName(getViewSelection());
            loadOptions.setOrientationViewRotation(getViewRotation());
            loadOptions.setDisabledImages(getDisabledImages());
            return loadOptions;
        }
    }
}
