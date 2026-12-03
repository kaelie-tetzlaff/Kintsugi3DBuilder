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

import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.File;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class DirectoryChooserSelection implements Selection
{
    private final Supplier<File> initialDirectorySupplier;
    private final Consumer<File> advanceMethod;
    private final DirectoryChooser directoryChooser = new DirectoryChooser();
    private final SelectionPageController<?, ?> selectionPageController;
    private File chosenFile; // represents the file chosen through file chooser, which may or may not be the final selection

    public DirectoryChooserSelection(
        SelectionPageController<?, ?> selectionPageController, Supplier<File> initialDirectorySupplier, Consumer<File> advanceMethod)
    {
        this.selectionPageController = selectionPageController;
        this.initialDirectorySupplier = initialDirectorySupplier;
        this.advanceMethod = advanceMethod;
    }

    @Override
    public void onRefresh()
    {
        directoryChooser.setInitialDirectory(initialDirectorySupplier.get());
    }

    @Override
    public void onSelect()
    {
        Window owner = ((Stage) selectionPageController.getRootNode().getScene().getWindow()).getOwner();
        File file = directoryChooser.showDialog(owner);
        if (file != null)
        {
            directoryChooser.setInitialDirectory(file);
            chosenFile = file;
        }
        else
        {
            selectionPageController.deselect();
        }
    }

    @Override
    public void advanceAsSelection()
    {
        advanceMethod.accept(chosenFile);
    }
}
