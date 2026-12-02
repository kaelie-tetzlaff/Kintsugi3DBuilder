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

package kintsugi3d.fx.controllers.modals.systemsettings;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseEvent;
import javafx.stage.Window;
import kintsugi3d.builder.util.ApplicationFolders;
import kintsugi3d.fx.core.ExceptionHandling;
import kintsugi3d.fx.core.JavaFXState;
import kintsugi3d.fx.internal.ObservableCacheModel;
import kintsugi3d.fx.internal.ObservableGeneralSettingsModel;
import kintsugi3d.fx.util.SafeFloatStringConverter;
import kintsugi3d.fx.util.SafeNumberStringConverter;
import kintsugi3d.fx.util.StaticUtilities;
import org.jetbrains.annotations.NotNull;

import java.awt.*;
import java.io.File;
import java.io.IOException;

public class CacheSettingsController implements SystemSettingsControllerBase
{
    @FXML private CheckBox sizeCheck;
    @FXML private CheckBox recentCheck;
    @FXML private CheckBox timeCheck;
    @FXML private TextField numGB;
    @FXML private TextField numRecent;
    @FXML private TextField numDays;
    @FXML private Label previewImageCacheLabel;
    @FXML private Label specularFitCacheLabel;
    @FXML private Label cacheSizeLabel;

    private ObservableCacheModel cacheModel;

    @Override
    public final void initializePage(Window parentWindow, @NotNull JavaFXState state)
    {
        previewImageCacheLabel.setText(ApplicationFolders.getPreviewImagesRootDirectory().toString());
        specularFitCacheLabel.setText(ApplicationFolders.getFitCacheRootDirectory().toString());

        cacheModel = state.getCacheModel();
        StringBinding cacheSizeTextBase = Bindings.createStringBinding(
            () -> String.format("Cache Size: %.2fGB", cacheModel.getCacheSizeGB()), cacheModel.getCacheSizeGBProperty());

        // Three cases for cache size label:
        // 1. Cache size previously calculated
        // 2. Cache size previously calculated but being recalculated
        // 3. Cache size not yet calculated; calculation should be in progress.
        cacheSizeLabel.textProperty().bind(Bindings.when(cacheModel.getCacheSizeGBProperty().greaterThanOrEqualTo(0.0))
            .then(Bindings.when(cacheModel.getCacheSizeCalcInProgressProperty())
                .then(cacheSizeTextBase.concat(" (calculating...)"))
                .otherwise(cacheSizeTextBase))
            .otherwise(new ReadOnlyStringWrapper("Cache Size: (calculating...)")));

        // Request a refresh of the cache size without an explicit callback.
        // Don't force a new refresh since we don't want to essentially spam an endless queue of refresh requests.
        cacheModel.requestCacheSizeRefresh(false);

        bind(state.getSettingsModel());
    }

    private void bind(@NotNull ObservableGeneralSettingsModel injectedSettingsModel)
    {
        sizeCheck.selectedProperty().bindBidirectional(injectedSettingsModel.getBooleanProperty("sizePromptEnabled"));
        recentCheck.selectedProperty().bindBidirectional(injectedSettingsModel.getBooleanProperty("recentPromptEnabled"));
        timeCheck.selectedProperty().bindBidirectional(injectedSettingsModel.getBooleanProperty("fileAgePromptEnabled"));

        numGB.textProperty().bindBidirectional(injectedSettingsModel.getNumericProperty("cacheSizeLimit"),
            new SafeFloatStringConverter(32.0f));
        StaticUtilities.makeClampedNumeric(0.0, Double.POSITIVE_INFINITY, numGB);

        numRecent.textProperty().bindBidirectional(injectedSettingsModel.getNumericProperty("recentProjectLimit"),
            new SafeNumberStringConverter(5));
        StaticUtilities.makeClampedInteger(0, Integer.MAX_VALUE, numRecent);

        numDays.textProperty().bindBidirectional(injectedSettingsModel.getNumericProperty("fileAgeLimit"),
            new SafeNumberStringConverter(30));
        StaticUtilities.makeClampedInteger(0, Integer.MAX_VALUE, numDays);
    }

    @FXML private void openDirectory(@NotNull MouseEvent e)
    {
        if (!(e.getSource() instanceof Label))
        {
            return;
        }

        Label label = (Label) e.getSource();
        File file = new File(label.getText());
        if (!file.exists())
        {
            ButtonType ok = new ButtonType("OK", ButtonData.CANCEL_CLOSE);

            Alert alert = new Alert(AlertType.NONE, String.format("Cache path not found: %s", label.getText()), ok);

            alert.setTitle("Cache path not found");
            alert.show();
            return;
        }

        try
        {
            Desktop.getDesktop().open(file);
        }
        catch(IOException ioe)
        {
            ExceptionHandling.error("Failed to open project directory", ioe);
        }
    }

    @FXML private void clearCache()
    {
        cacheModel.clearCachePrompt();
    }

    @FXML private void cleanUpCacheButton()
    {
        cacheModel.checkForCleanUpCachePrompt();
    }
}