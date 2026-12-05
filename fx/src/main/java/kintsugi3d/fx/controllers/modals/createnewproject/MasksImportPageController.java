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

import kintsugi3d.fx.controllers.modals.createnewproject.inputsources.ValidatedInputSource;
import kintsugi3d.fx.controllers.paged.DirectoryChooserSelection;
import kintsugi3d.fx.controllers.paged.NonSupplierSelectionPageController;
import kintsugi3d.fx.controllers.paged.Selection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractMap.SimpleEntry;
import java.util.List;
import java.util.Map.Entry;
import java.util.Objects;

public class MasksImportPageController extends NonSupplierSelectionPageController<ValidatedInputSource>
{
    private @Nullable ValidatedInputSource source;

    private final Selection useImported = new Selection()
    {
        @Override
        public boolean isEnabled()
        {
            return validateSource().hasProjectMasks();
        }

        @Override
        public boolean tryAdvanceAsSelection()
        {
            // Project should already have this masks directory initialized from earlier page
            // "null" is the indicator for setMasksDirectory to set back to default, when setMasksEnabled is also true.
            ValidatedInputSource validatedSource = validateSource();
            validatedSource.setMasksDirectory(null);
            validatedSource.setMasksEnabled(true);
            return true;
        }
    };

    /**
     * Lazily loaded in getChoices to allow it to safely capture the controller.
     */
    private Selection customMasks;

    private final Selection noMasks = () ->
    {
        ValidatedInputSource validatedSource = validateSource();
        validatedSource.setMasksDirectory(null);
        validatedSource.setMasksEnabled(false);
        return true;
    };

    @Override
    protected final @NotNull String getPrompt()
    {
        return "Do you want to import masks?";
    }

    @Override
    protected final @NotNull List<Entry<String, Selection>> getChoices()
    {
        if (customMasks == null)
        {
            customMasks = new DirectoryChooserSelection(this,
                chosenFile ->
                {
                    ValidatedInputSource validatedSource = validateSource();
                    validatedSource.setMasksDirectory(chosenFile);
                    validatedSource.setMasksEnabled(true);
                    return true;
                },
                () -> validateSource().getInitialMasksDirectory()
            );
        }

        return List.of(
            new SimpleEntry<>("Use imported project masks", useImported),
            new SimpleEntry<>("Choose masks directory", customMasks),
            new SimpleEntry<>("Do not use masks", noMasks));
    }

    @Override
    protected final boolean canBeConfirmation()
    {
        return true;
    }

    @Override
    public final boolean tryConfirm()
    {
        return validateSource().confirm();
    }

    private @NotNull ValidatedInputSource validateSource()
    {
        return Objects.requireNonNull(source, "Input source was not specified.");
    }

    @Override
    public final void receiveData(@Nullable ValidatedInputSource data)
    {
        source = data;
    }
}
