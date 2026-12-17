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

package kintsugi3d.fx.controllers.modals.workspace;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.texture.ImageReplacer;
import kintsugi3d.builder.rendering.Rendering;
import kintsugi3d.fx.controllers.paged.DataReceiverPageControllerBase;
import kintsugi3d.fx.core.ExceptionHandling;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

public class ReplaceImageController extends DataReceiverPageControllerBase<ImageReplacer>
{
    @FXML private Pane root;
    @FXML private ImageView currentImageView;
    @FXML private ImageView newImageView;
    @FXML private Label currentPath;
    @FXML private Label newPath;
    @FXML private Button newFileButton;

    private final FileChooser replacementFileChooser = new FileChooser();
    private Image currentImage;

    private @Nullable ImageReplacer data;

    @Override
    public final Region getRootNode() { return root; }

    @Override
    public final void initPage()
    {
        newFileButton.getStyleClass().add("dark-button");
        replacementFileChooser.setTitle("Replace with...");
        replacementFileChooser.getExtensionFilters().add(new ExtensionFilter("Texture image", "*.png"));
        setCurrentDirectoryFile(Global.io().getLoadedViewSet().getSupportingFilesDirectory());

        setCanConfirm(true);
        setCanAdvance(true);
    }

    @Override
    public void refresh()
    {
    }

    @Override
    public final boolean tryConfirm()
    {
        // Texture replacement must happen on graphics thread.
        Rendering.runLater(() ->
        {
            try
            {
                // Try to load the texture
                // If successful, this should trigger saving the project and also notify observers that the texture has changed.
                validateData().replace(ReplaceImageController::handleError);
            }
            catch (IOException | RuntimeException e)
            {
                handleError(e);
            }
        });

        return true;
    }

    private static void handleError(Throwable e)
    {
        ExceptionHandling.error("Error replacing texture", e);
    }

    private void updateNewTexture()
    {
        if (data != null)
        {
            if (data.getNewImage() == null)
            {
                newImageView.setImage(currentImage);
                newPath.setText(data.getCurrentImage().getPath());
            }
            else
            {
                Image newImage = new Image(data.getNewImage().toURI().toString(), 72, 72, false, false);
                newImageView.setImage(newImage);
                newPath.setText(data.getNewImage().getPath());
            }
        }
    }

    private void setCurrentDirectoryFile(@Nullable File currentDirectoryFile)
    {
        // Sets FileChooser defaults
        if (currentDirectoryFile != null)
        {
            replacementFileChooser.setInitialDirectory(currentDirectoryFile);
            replacementFileChooser.setInitialFileName(currentDirectoryFile.getName());
        }
    }

    @Override
    public final void receiveData(@Nullable ImageReplacer newData)
    {
        Objects.requireNonNull(newData, "Image replacement data may not be null.");
        data = newData;

        currentImage = new Image(data.getCurrentImage().toURI().toString(), 72, 72, false, false);
        currentImageView.setImage(currentImage);
        currentPath.setText(data.getCurrentImage().getPath());
        updateNewTexture();
    }

    private @NotNull ImageReplacer validateData()
    {
        return Objects.requireNonNull(data, "Image replacement data has not been provided.");
    }

    @FXML
    public final void openFileBrowser()
    {
        validateData()
            .setNewImage(replacementFileChooser.showOpenDialog(root.getScene().getWindow()));
        updateNewTexture();
    }
}
