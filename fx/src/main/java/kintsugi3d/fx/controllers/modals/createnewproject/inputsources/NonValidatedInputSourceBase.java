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

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.stage.Window;
import kintsugi3d.builder.resources.project.MissingImagesException;
import kintsugi3d.fx.core.ExceptionHandling;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

public abstract class NonValidatedInputSourceBase implements NonValidatedInputSource
{
    private final Supplier<File> specifyProjectFileToSave;

    private final Collection<File> disabledImages = new ArrayList<>(8);

    protected NonValidatedInputSourceBase(Supplier<File> specifyProjectFileToSave)
    {
        this.specifyProjectFileToSave = specifyProjectFileToSave;
    }

    @Override
    public final File specifyProjectFileToSave()
    {
        return specifyProjectFileToSave.get();
    }

    @Override
    public final @NotNull Collection<File> getDisabledImages()
    {
        return Collections.unmodifiableCollection(disabledImages);
    }

    @Override
    public final void clearDisabledImages()
    {
        disabledImages.clear();
    }

    @Override
    public final void disableImages(@NotNull Collection<File> imagesToDisable)
    {
        disabledImages.addAll(imagesToDisable);
    }

    @Override
    public final boolean tryValidate(@NotNull Consumer<ValidatedInputSource> successCallback, @NotNull Window parentWindow)
    {
        try
        {
            successCallback.accept(validate());
            return true;
        }
        catch (MissingImagesException e)
        {
            if (confirmDisableMissingImages(e, this, parentWindow))
            {
                try
                {
                    successCallback.accept(validate());
                    return true;
                }
                catch (Exception e2)
                {
                    handleGenericImportException(e2);

                    // Reset disabled images if it still fails.
                    clearDisabledImages();

                    return false;
                }

            }
            else
            {
                return false;
            }
        }
        catch (Exception e)
        {
            handleGenericImportException(e);
            return false;
        }
    }

    private static boolean confirmDisableMissingImages(
        @NotNull MissingImagesException exception, @NotNull NonValidatedInputSource data, @NotNull Window parentWindow)
    {
        Collection<File> missingImgs = exception.getMissingImgs();

        ButtonType cancel = new ButtonType("Cancel", ButtonData.LEFT);
        ButtonType skipMissingCams = new ButtonType("Disable Missing Cameras", ButtonData.RIGHT);

        Alert alert = new Alert(AlertType.NONE,
            String.format("Imported object is missing %d images.", missingImgs.size()),
            cancel, skipMissingCams);

        // Force the window back to the correct size in case of race conditions with the OS (esp. on Linux)
        ChangeListener<? super Number> forceSize =
            (obs, oldValue, newValue) ->
                Platform.runLater(() ->
                {
                    alert.getDialogPane().autosize();
                    alert.getDialogPane().getScene().getWindow().sizeToScene();
                });
        alert.getDialogPane().widthProperty().addListener(forceSize);
        alert.getDialogPane().heightProperty().addListener(forceSize);

        ((ButtonBase) alert.getDialogPane().lookupButton(skipMissingCams)).setOnAction(event ->
            data.disableImages(exception.getMissingImgs()));

        alert.setTitle("Project is Missing Images");
        return Objects.equals(alert.showAndWait().orElse(null), skipMissingCams);
    }

    private static void handleGenericImportException(@NotNull Exception e)
    {
        ExceptionHandling.error("Error importing images", e);
    }
}
