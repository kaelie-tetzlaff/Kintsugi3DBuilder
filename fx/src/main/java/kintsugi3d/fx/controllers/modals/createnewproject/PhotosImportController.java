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

package kintsugi3d.fx.controllers.modals.createnewproject;

import kintsugi3d.fx.controllers.modals.createnewproject.inputsources.NonValidatedInputSource;
import kintsugi3d.fx.controllers.modals.createnewproject.inputsources.ValidatedInputSource;
import kintsugi3d.fx.controllers.paged.DataSupplierSelectionPageController;
import kintsugi3d.fx.controllers.paged.DirectoryChooserSelection;
import kintsugi3d.fx.controllers.paged.Selection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractMap.SimpleEntry;
import java.util.List;
import java.util.Map.Entry;
import java.util.Objects;

public class PhotosImportController extends DataSupplierSelectionPageController<NonValidatedInputSource, ValidatedInputSource>
{
    private @Nullable NonValidatedInputSource source;

    private final Selection useImported = new Selection()
    {
        @Override
        public boolean isEnabled()
        {
            return getSourceNonNull().hasProjectMasks();
        }

        @Override
        public boolean tryAdvanceAsSelection()
        {
            // Project should already have this masks directory initialized from earlier page
            // "null" is the indicator for setMasksDirectory to set back to default, when setMasksEnabled is also true.
            NonValidatedInputSource sourceNonNull = getSourceNonNull();
            sourceNonNull.clearFullResImageDirectoryOverride();
            sourceNonNull.clearDisabledImages();
            return sourceNonNull.tryValidate(getPage()::setOutData, getRootNode().getScene().getWindow());
        }
    };

    /**
     * Lazily loaded in getChoices to allow it to safely capture the controller.
     */
    private Selection customPhotos;

    @Override
    protected final String getPrompt()
    {
        return "How do you want to import photos?";
    }

    @Override
    protected final List<Entry<String, Selection>> getChoices()
    {
        if (customPhotos == null)
        {
            customPhotos = new DirectoryChooserSelection(this,
                chosenFile ->
                {
                    NonValidatedInputSource sourceNonNull = getSourceNonNull();
                    sourceNonNull.overrideFullResImageDirectory(chosenFile);
                    sourceNonNull.clearDisabledImages();
                    return sourceNonNull.tryValidate(getPage()::setOutData, getRootNode().getScene().getWindow());
                },
                () -> getSourceNonNull().getInitialPhotosDirectory()
            );
        }

        return List.of(
            new SimpleEntry<>("Use imported photos", useImported),
            new SimpleEntry<>("Choose photos directory", customPhotos));
    }

    private @NotNull NonValidatedInputSource getSourceNonNull()
    {
        return Objects.requireNonNull(source, "Input source was not specified.");
    }

    @Override
    public final void receiveData(@Nullable NonValidatedInputSource data)
    {
        source = data;
    }

    @Override
    public final boolean tryConfirm()
    {
        ValidatedInputSource outData = getPage().getOutData();
        return outData != null && outData.confirm();
    }
}
