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

import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Collection;

public interface InputSource
{
    /**
     * Return the known masks directory.
     *
     * @return the masks directory
     */
    @Nullable File getMasksDirectory();

    /**
     * Implicitly also sets masksEnabled to true.
     * @param file If null, indicates that the masks directory should be reset to its original value.
     */
    void setMasksDirectory(@Nullable File file);

    boolean areMasksEnabled();

    /**
     * Enable or disable masks.  After disabling and re-enabling,getMasksDirectory should retain the same file path
     * that it had before it was first disabled.
     * @param masksEnabled
     */
    void setMasksEnabled(boolean masksEnabled);

    /**
     * For setting the initial directory of the masks directory chooser. Not guaranteed to be the actual masks directory.
     *
     * @return a directory which will hopefully be close to the actual masks directory so the user will find it quickly
     */
    File getInitialMasksDirectory();

    boolean hasProjectMasks();

    File specifyProjectFileToSave();

    Collection<File> getDisabledImages();
}
