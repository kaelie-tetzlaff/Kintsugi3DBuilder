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

package kintsugi3d.fx.controllers.modals.workflow.tonecalibration;

import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.fx.controllers.paged.FileChooserSelection;
import kintsugi3d.fx.controllers.paged.NonDataSelectionPageController;
import kintsugi3d.fx.controllers.paged.Selection;
import kintsugi3d.fx.internal.ObservableProjectModel;
import kintsugi3d.fx.util.StaticUtilities;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Optional;

public class SelectToneCalibrationImageController extends NonDataSelectionPageController
{
    private static final Logger LOG = LoggerFactory.getLogger(SelectToneCalibrationImageController.class);

    private final Selection primaryView = () ->
    {
        View view = Global.io().getLoadedViewSet().getPrimaryView();
        if (view != null)
        {
            try
            {
                // Just validate that the full res image file exists.
                view.findFullResImageFile();

                // Don't remember the image if it was just the calibrated primary view.
                // (We don't want users to be given the default option to use the old view for the eyedropper step
                // if they switch to a new calibrated view.)
                return tryAdvanceForFile(null);
            }
            catch (FileNotFoundException e)
            {
                error("File not found", String.format("Could not find file: %s", view.getFullResImageFile()));
                return false;
            }
        }
        else
        {
            error("No primary view selected", "No primary view selected.");
            return false;
        }
    };

    /**
     * Lazily loaded in getChoices to allow it to safely capture the controller.
     */
    private FileChooserSelection selectImageFile;

    private final Selection previousImage = new Selection()
    {
        @Override
        public @NotNull String getDetails()
        {
            return String.format("Selected: %s", getState().getProjectModel().getColorCheckerFile().getName());
        }

        @Override
        public boolean tryAdvanceAsSelection()
        {
            ensureLuminanceEncodingExists();
            return true;
        }
    };

    @Override
    protected final Selection getInitialSelection()
    {
        if (hasPreviousColorCheckerImage())
        {
            return previousImage;
        }
        else
        {
            return primaryView;
        }
    }

    @Override
    protected final @NotNull String getPrompt()
    {
        return "What image do you want to use for tone calibration?";
    }

    @Override
    protected final @NotNull List<Entry<String, Selection>> getChoices()
    {
        if (selectImageFile == null)
        {
            selectImageFile = new FileChooserSelection(this, this::tryAdvanceForFile, this::getInitialDirectory);
            selectImageFile.getFileChooser().setTitle("Select tone calibration image");
        }

        List<Entry<String, Selection>> choices = new ArrayList<>(3);
        choices.add(new SimpleEntry<>("Use calibrated reference view", primaryView));
        choices.add(new SimpleEntry<>("Select image from file...", selectImageFile));

        if (hasPreviousColorCheckerImage())
        {
            choices.add(new SimpleEntry<>("Use previously chosen image", previousImage));
        }
        else
        {
            choices.add(new SimpleEntry<>("Skip (no tone curve)", () -> true));
        }

        return choices;
    }

    private boolean hasPreviousColorCheckerImage()
    {
        ObservableProjectModel project = getState().getProjectModel();
        return project.getColorCheckerFile() != null && project.getColorCheckerFile().exists();
    }

    private boolean tryAdvanceForFile(@Nullable File imageFile)
    {
        if (confirmAndClearLuminanceEncoding())
        {
            // Luminance encoding was cleared.

            if (imageFile != null)
            {
                LOG.debug("Setting new color calibration image: {}", imageFile);
            }
            else
            {
                LOG.debug("No explicit color calibration image set.");
            }

            getState().getProjectModel().setColorCheckerFile(imageFile);

            // Now create a default luminance encoding.
            ensureLuminanceEncodingExists();

            return true;
        }
        else
        {
            // User canceled after warning.
            return false;
        }
    }

    /**
     *
     * @return true if user cancelled; false otherwise (luminance encoding is cleared).
     */
    private static boolean confirmAndClearLuminanceEncoding()
    {
        ViewSet viewSet = Global.io().getLoadedViewSet();
        if (viewSet.hasCustomLuminanceEncoding())
        {
            Dialog<ButtonType> alert = StaticUtilities.createConfirmDialog("This will clear any previous tone calibration values!");
            alert.setHeaderText("Change tone calibration image?");
            Optional<@NotNull ButtonType> confirmResult = alert.showAndWait();
            if (confirmResult.isEmpty() || !Objects.equals(confirmResult.get(), ButtonType.OK))
            {
                return false;
            }
        }

        viewSet.clearLuminanceEncoding();
        return true;
    }

    private static void ensureLuminanceEncodingExists()
    {
        ViewSet viewSet = Global.io().getLoadedViewSet();
        if (!viewSet.hasCustomLuminanceEncoding())
        {
            // Skip was not selected and view set doesn't currently have a luminance encoding:
            // Give it a "dummy" encoding so that the checkbox is selected by default on the next page.
            viewSet.setLuminanceEncoding(new double[]{1.0}, new byte[]{(byte) 0xFF});
        }
    }

    private File getInitialDirectory()
    {
        File colorCheckerFile = getState().getProjectModel().getColorCheckerFile();
        if (colorCheckerFile != null && colorCheckerFile.exists())
        {
            return colorCheckerFile.getParentFile();
        }
        else
        {
            ViewSet viewSet = Global.io().getLoadedViewSet();
            return viewSet.getFullResImageDirectory();
        }
    }
}
