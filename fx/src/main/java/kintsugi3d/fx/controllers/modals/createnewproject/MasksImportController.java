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

import javafx.fxml.FXML;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;
import kintsugi3d.fx.controllers.modals.createnewproject.inputsources.ValidatedInputSource;
import kintsugi3d.fx.controllers.paged.DataReceiverPageControllerBase;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.Objects;

public class MasksImportController extends DataReceiverPageControllerBase<ValidatedInputSource>
{
    @FXML private Pane rootPane;

    @FXML private ToggleButton useProjectMasksButton;
    @FXML private ToggleButton customMasksDirButton;
    @FXML private ToggleButton noMasksButton;

    private DirectoryChooser masksDirectoryChooser;

    private ValidatedInputSource source;
    private File fileChooserMasksDir; //represents the file chosen through file chooser, which may or may not be the final masks selection
    private ToggleGroup toggleGroup;

    @Override
    public final Region getRootNode()
    {
        return rootPane;
    }

    @Override
    public final void initPage()
    {
        masksDirectoryChooser = new DirectoryChooser();

        toggleGroup = new ToggleGroup();
        toggleGroup.getToggles().add(useProjectMasksButton);
        toggleGroup.getToggles().add(customMasksDirButton);
        toggleGroup.getToggles().add(noMasksButton);

        getCanAdvanceObservable().bind(toggleGroup.selectedToggleProperty().isNotNull());

        toggleGroup.selectedToggleProperty().addListener((observable, oldValue, newValue) ->
        {
            if (Objects.equals(newValue, customMasksDirButton))
            {
                chooseMasksDir((Stage) rootPane.getScene().getWindow());
            }
        });

        setCanConfirm(true);
    }

    @Override
    public final void refresh()
    {
        masksDirectoryChooser.setInitialDirectory(source.getInitialMasksDirectory());
        useProjectMasksButton.setDisable(!source.hasProjectMasks());
    }

    @Override
    public final boolean tryAdvance()
    {
        if (customMasksDirButton.isSelected())
        {
            source.setMasksDirectory(fileChooserMasksDir);
            source.setMasksEnabled(true);
        }
        else if (noMasksButton.isSelected())
        {
            source.setMasksDirectory(null);
            source.setMasksEnabled(false);
        }
        else
        {
            // Otherwise, project should already have this masks directory initialized from earlier page
            // "null" is the indicator for setMasksDirectory to set back to default, when setMasksEnabled is also true.
            source.setMasksDirectory(null);
            source.setMasksEnabled(true);
        }

        return true;
    }

    @Override
    public final boolean tryConfirm()
    {
        return source.confirm();
    }

    @FXML
    private void chooseMasksDir(@NotNull Stage stage)
    {
        // Don't show directory chooser when deselecting
        if (customMasksDirButton.isSelected())
        {
            File file = masksDirectoryChooser.showDialog(stage.getOwner());
            if (file != null)
            {
                masksDirectoryChooser.setInitialDirectory(file);
                fileChooserMasksDir = file;
            }
            else
            {
                toggleGroup.selectToggle(null);
            }
        }
    }

    @Override
    public final void receiveData(ValidatedInputSource data)
    {
        source = data;
    }
}
