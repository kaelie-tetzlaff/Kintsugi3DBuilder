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
import kintsugi3d.builder.io.imageset.MetashapeImageSetInfo;
import kintsugi3d.builder.io.metashape.MetashapeModel;
import kintsugi3d.builder.resources.project.MissingImagesException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.function.Supplier;

public class MetashapeProjectInputSource extends NonValidatedInputSourceBase
{
    private MetashapeModel model;

    public MetashapeProjectInputSource(Supplier<File> specifyProjectFileToSave)
    {
        super(specifyProjectFileToSave);
    }

    @Override
    public final @Nullable File getMasksDirectory()
    {
        return model.getChunk().getMasksDirectory();
    }

    @Override
    public final void setMasksDirectory(File file)
    {
        // If null, then there is no override, so it reverts to the original masks directory.
        model.getChunk().setMasksDirectoryOverride(file);
        setMasksEnabled(true);
    }

    @Override
    public final boolean areMasksEnabled()
    {
        return model.getChunk().areMasksEnabled();
    }

    @Override
    public final void setMasksEnabled(boolean masksEnabled)
    {
        model.getChunk().setMasksEnabled(masksEnabled);
    }

    @Override
    public final File getInitialMasksDirectory()
    {
        File masksDir = model.getChunk().getMasksDirectory();
        //TODO: might change this because it dumps the user deep into metashape project structure
        return (masksDir != null ? masksDir : model.getChunk().getPsxFile()).getParentFile();
    }

    @Override
    public final boolean hasProjectMasks()
    {
        return model.getChunk().hasImportedMasks();
    }

    public final @NotNull MetashapeProjectInputSource setMetashapeModel(MetashapeModel model)
    {
        this.model = model;
        return this;
    }

    @Override
    public final File getInitialPhotosDirectory()
    {
        return new File(model.getChunk().getParentDocument().getPsxFilePath()).getParentFile();
    }

    @Override
    public final @NotNull MetashapeProjectInputSource overrideFullResImageDirectory(@NotNull File directory)
    {
        model.getLoadPreferences().setFullResOverride(directory);
        return this;
    }

    @Override
    public final @NotNull MetashapeProjectInputSource clearFullResImageDirectoryOverride()
    {
        model.getLoadPreferences().setFullResOverride(null);
        return this;
    }

    @Override
    public final @NotNull ValidatedInputSource validate() throws FileNotFoundException, MissingImagesException
    {
        return new ValidatedMetashapeProjectInputSource(this);
    }

    private static class ValidatedMetashapeProjectInputSource extends ValidatedInputSourceBase
    {
        private final @NotNull MetashapeProjectInputSource original;

        ValidatedMetashapeProjectInputSource(@NotNull MetashapeProjectInputSource original)
            throws FileNotFoundException, MissingImagesException
        {
            super(original, new MetashapeImageSetInfo(original.model, original.getDisabledImages()));
            this.original = original;
        }

        @Override
        public final boolean confirm()
        {
            File projectFileToSave = specifyProjectFileToSave();

            if (projectFileToSave != null)
            {
                original.model.getLoadPreferences().setOrientationViewName(getViewSelection());
                original.model.getLoadPreferences().setOrientationViewRotateDegrees(getViewRotation());
                original.model.getLoadPreferences().setDisabledImageFiles(getDisabledImages());
                Global.io().requestLoadFromMetashapeModel(projectFileToSave, original.model);
                return true;
            }
            else
            {
                return false;
            }
        }
    }
}
