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

import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

public class MasksImportPageController extends NonSupplierSelectionPageController<ValidatedInputSource>
{
    private ValidatedInputSource source;

    @Override
    protected final String getPrompt()
    {
        return "Do you want to import masks?";
    }

    @Override
    protected final Set<Entry<String, Selection>> getChoices()
    {
        return Map.of(
                "Use imported project masks", new Selection()
                {
                    @Override
                    public boolean isEnabled()
                    {
                        return source.hasProjectMasks();
                    }

                    @Override
                    public void advanceAsSelection()
                    {
                        // Project should already have this masks directory initialized from earlier page
                        // "null" is the indicator for setMasksDirectory to set back to default, when setMasksEnabled is also true.
                        source.setMasksDirectory(null);
                        source.setMasksEnabled(true);
                    }
                },
                "Choose masks directory", new DirectoryChooserSelection(this,
                    () -> source.getInitialMasksDirectory(),
                    chosenFile ->
                    {
                        source.setMasksDirectory(chosenFile);
                        source.setMasksEnabled(true);
                    }),
                "Do not use masks", () ->
                {
                    source.setMasksDirectory(null);
                    source.setMasksEnabled(false);
                })
            .entrySet();
    }

    @Override
    protected final boolean alwaysConfirms()
    {
        return true;
    }

    @Override
    public final boolean tryConfirm()
    {
        return source.confirm();
    }

    @Override
    public final void receiveData(ValidatedInputSource data)
    {
        source = data;
    }
}
