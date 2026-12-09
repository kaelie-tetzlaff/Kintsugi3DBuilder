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

package kintsugi3d.fx.controllers.paged;

import javafx.stage.Stage;
import javafx.stage.Window;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

abstract class FilesystemChooserSelection implements Selection
{
    private final @Nullable Supplier<File> initialDirectorySupplier;
    private final Function<File, String> filenameFormatter;
    private final Predicate<File> advanceMethod;
    private final SelectionPageController<?, ?> selectionPageController;
    private File chosenFile; // represents the file chosen through file chooser, which may or may not be the final selection

    FilesystemChooserSelection(
        SelectionPageController<?, ?> selectionPageController, Predicate<File> advanceMethod,
        @Nullable Supplier<File> initialDirectorySupplier, Function<File, String> filenameFormatter)
    {
        this.initialDirectorySupplier = initialDirectorySupplier;
        this.filenameFormatter = filenameFormatter;
        this.advanceMethod = advanceMethod;
        this.selectionPageController = selectionPageController;
    }

    abstract void setInitialDirectory(File file);

    abstract File showDialog(Window owner);

    @Override
    public final void onRefresh()
    {
        if (initialDirectorySupplier != null)
        {
            setInitialDirectory(initialDirectorySupplier.get());
        }
    }

    /**
     * Also re-enables the next page in case another selection had disabled it.
     * @return
     */
    @Override
    public final boolean trySelect()
    {
        Window owner = ((Stage) selectionPageController.getRootNode().getScene().getWindow()).getOwner();
        File file = showDialog(owner);
        if (file != null)
        {
            if (file.isDirectory())
            {
                setInitialDirectory(file);
            }
            else
            {
                setInitialDirectory(file.getParentFile());
            }

            // If another selection had disabled the next page, re-enable it here.
            selectionPageController.getPage().setNextPageEnabled(true);

            chosenFile = file;
            return true;
        }
        else
        {
            selectionPageController.deselect();
            return false;
        }
    }

    @Override
    public final @NotNull String getDetails()
    {
        return String.format("Selected: %s", filenameFormatter.apply(chosenFile));
    }

    @Override
    public final boolean tryAdvanceAsSelection()
    {
        return advanceMethod.test(chosenFile);
    }
}
