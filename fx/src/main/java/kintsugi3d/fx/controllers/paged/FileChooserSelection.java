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

import javafx.stage.FileChooser;
import javafx.stage.Window;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class FileChooserSelection extends FilesystemChooserSelection
{
    private final FileChooser fileChooser = new FileChooser();

    public FileChooserSelection(
        SelectionPageController<?, ?> selectionPageController, Predicate<File> advanceMethod,
        @Nullable Supplier<File> initialDirectorySupplier, Function<File, String> filenameFormatter)
    {
        super(selectionPageController, advanceMethod, initialDirectorySupplier, filenameFormatter);
    }

    /**
     * Uses a default filename formatter that includes the file name alone.
     * @param selectionPageController
     * @param advanceMethod
     * @param initialDirectorySupplier
     */
    public FileChooserSelection(
        SelectionPageController<?, ?> selectionPageController, Predicate<File> advanceMethod, @Nullable Supplier<File> initialDirectorySupplier)
    {
        this(selectionPageController, advanceMethod, initialDirectorySupplier, File::getName);
    }

    public @NotNull FileChooser getFileChooser()
    {
        return fileChooser;
    }

    @Override
    protected void setInitialDirectory(File file)
    {
        fileChooser.setInitialDirectory(file);
    }

    @Override
    protected File showDialog(Window owner)
    {
        return fileChooser.showOpenDialog(owner);
    }
}
