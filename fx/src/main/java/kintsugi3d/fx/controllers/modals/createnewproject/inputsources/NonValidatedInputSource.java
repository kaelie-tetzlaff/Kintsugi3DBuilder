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

import javafx.stage.Window;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.Collection;
import java.util.function.Consumer;

public interface NonValidatedInputSource extends InputSource
{
    File getInitialPhotosDirectory();

    void clearDisabledImages();

    void disableImages(Collection<File> imagesToDisable);

    /**
     * Specifies an image directory (overriding any implicit directory location from the camera calibration data).
     * @param directory
     * @throws Exception
     */
    @NotNull NonValidatedInputSource overrideFullResImageDirectory(@NotNull File directory);

    @NotNull NonValidatedInputSource clearFullResImageDirectoryOverride();

    ValidatedInputSource validate() throws Exception;

    boolean tryValidate(Consumer<ValidatedInputSource> successCallback, Window parentWindow);
}
