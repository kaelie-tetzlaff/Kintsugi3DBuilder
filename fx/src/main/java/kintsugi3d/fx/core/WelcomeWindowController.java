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

package kintsugi3d.fx.core;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.binding.BooleanExpression;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.Dialog;
import javafx.scene.control.MenuItem;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.io.RecentProjects;
import kintsugi3d.builder.io.ViewSetReaderFromVSET;
import kintsugi3d.fx.experience.SystemSettings;
import kintsugi3d.fx.internal.ObservableCacheModel;
import kintsugi3d.fx.util.StaticUtilities;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

public class WelcomeWindowController
{
    private static final Logger LOG = LoggerFactory.getLogger(WelcomeWindowController.class);

    private static WelcomeWindowController instance;

    static WelcomeWindowController getInstance()
    {
        //noinspection StaticVariableUsedBeforeInitialization
        return instance;
    }

    @FXML private Button recent1;
    @FXML private Button recent2;
    @FXML private Button recent3;
    @FXML private Button recent4;
    @FXML private Button recent5;

    @FXML private SplitMenuButton recentProjectsSplitMenuButton;

    private final List<Button> recentButtons = new ArrayList<>(5);

    private Stage window;
    private Window parentWindow;

    private Runnable userDocumentationHandler;

    private BooleanExpression shouldBeHidden;

    public final void init(@NotNull Stage injectedStage, @NotNull JavaFXState state, Runnable injectedUserDocumentationHandler)
    {
        //noinspection AssignmentToStaticFieldFromInstanceMethod
        instance = this;

        parentWindow = injectedStage.getOwner();
        window = injectedStage;
        userDocumentationHandler = injectedUserDocumentationHandler;

        recentButtons.add(recent1);
        recentButtons.add(recent2);
        recentButtons.add(recent3);
        recentButtons.add(recent4);
        recentButtons.add(recent5);

        RecentProjectsHelper.updateAllControlStructures();

        shouldBeHidden = ExperienceManager.getInstance().getAnyModalOpenProperty()
            .or(ProgressBarsController.getInstance().getProcessingProperty())
            .or(state.getProjectModel().getProjectOpenProperty());

        InvalidationListener windowHide = obs ->
            // Delay to allow it to catch if the main window is being closed.
            Platform.runLater(() ->
            {
                if (parentWindow.isShowing()) // Try to prevent race condition when closing main window.
                {
                    if (shouldBeHidden.get())
                    {
                        window.hide();
                    }
                    else
                    {
                        window.show();
                    }
                }
            });
        shouldBeHidden.addListener(windowHide);

        // Try to prevent race condition when closing main window.
        parentWindow.showingProperty().addListener(obs ->
        {
            if (!parentWindow.isShowing())
            {
                shouldBeHidden.removeListener(windowHide);
            }
        });

        LOG.info("Checking for cache cleanup...");

        ObservableCacheModel cacheModel = state.getCacheModel();

        // Load cache size from file to avoid waiting for prompt.
        // If no cache size was stored in file, it shouldn't prompt until next time.
        cacheModel.initCacheSizeFromFile(() ->
            cacheModel.requestPromptForCacheCleanup(
                promptCacheSize -> cacheCleanupPrompt(promptCacheSize, cacheModel),
                promptCacheSize -> LOG.info("No cache cleanup needed (Size: {}GB)", promptCacheSize)));
    }

    /**
     * Prompt user to clear cache if conditions are met
     * @param promptCacheSize
     * @param cacheModel
     */
    private static void cacheCleanupPrompt(Double promptCacheSize, @NotNull ObservableCacheModel cacheModel)
    {
        LOG.info("Cache size: {}GB", promptCacheSize);

        ButtonType settings = new ButtonType("Settings...");
        Dialog<ButtonType> prompt = StaticUtilities.createConfirmDialog(
            String.format("The cache for Kintsugi 3D Builder contains older files that can be removed to free up disk space. Currently, the total size of the cache is %.2fGB. Would you like to clean up the cache by removing older files?",
                promptCacheSize),
            ButtonType.NO, ButtonType.YES, settings);
        prompt.setTitle("Clean Cache?");
        prompt.setHeaderText("Clean up old cache files?");

        prompt.showAndWait().ifPresent(response ->
        {
            if (response.equals(ButtonType.YES))
            {
                cacheModel.checkForCleanUpCachePrompt();
            }
            else if (response.equals(settings))
            {
                SystemSettings systemSettings = ExperienceManager.getInstance().getExperience(ExperienceManager.SYSTEM_SETTINGS, SystemSettings.class);
                Objects.requireNonNull(systemSettings, "Could not open system settings.").tryOpen(SystemSettings.CACHE);
            }
        });
    }

    private static void handleMenuItemSelection(@NotNull MenuItem item)
    {
        String projectName = item.getText();
        FrontendIO.openProjectFromFile(new File(projectName));
    }

    public final void splitMenuButtonActions(@NotNull ActionEvent actionEvent)
    {
        Object source = actionEvent.getSource();
        //user clicks on a menu item
        if (source.getClass().equals(MenuItem.class))
        {
            handleMenuItemSelection((MenuItem) actionEvent.getSource());
        }
        //user clicks on the button, so unroll the menu
        else
        {
            unrollMenu();
        }
    }

    public final void createProject()
    {
        if (!FrontendIO.isCreateProjectWindowOpen())
        {
            FrontendIO.createProject(parentWindow);
        }
    }

    @FXML
    private void openProject()
    {
        FrontendIO.getInstance().openProject(parentWindow);
    }

    @FXML
    private void userManual()
    {
        userDocumentationHandler.run();
    }

    private void unrollMenu()
    {
        recentProjectsSplitMenuButton.show();
    }

    public void hideMenu()
    {
        //recentProjectsSplitMenuButton.hide();
        //TODO: ONLY HIDE THE MENU WHEN THE USER'S MOUSE LEAVES THE CONTEXT MENU
    }

    public final void recentButton(@NotNull ActionEvent actionEvent)
    {
        Object source = actionEvent.getSource();
        //user clicks on a menu item
        if (source.getClass() == Button.class)
        {
            handleButtonSelection((Button) actionEvent.getSource());
        }
    }

    private void handleButtonSelection(Button item)
    {
        ArrayList<String> recentFileNames = (ArrayList<String>) RecentProjects.getInstance().getRecentProjectFilenames();
        int i = 0;
        for (Button button : recentButtons)
        {
            if (Objects.equals(button, item))
            {
                FrontendIO.openProjectFromFile(new File(recentFileNames.get(i)));
            }
            i++;
        }
    }

    @FXML
    public final void openSystemSettingsModal()
    {
        ExperienceManager.getInstance().getExperience(ExperienceManager.SYSTEM_SETTINGS).tryOpen();
    }

    @FXML
    public final void openAboutModal()
    {
        ExperienceManager.getInstance().getExperience(ExperienceManager.ABOUT).tryOpen();
    }

    public final void updateRecentProjects()
    {
        List<String> items = RecentProjects.getInstance().getRecentProjectFilenames();
        List<MenuItem> recentItems = RecentProjectsHelper.getMenuItems(items);

        recentProjectsSplitMenuButton.getItems().clear();
        //disable all quick action buttons then enable them if they hold a project
        for (Button button : recentButtons)
        {
            button.setDisable(true);
            button.setGraphic(null);
            button.setText("");
        }

        //disable split menu button then enable it if it holds projects
        recentProjectsSplitMenuButton.setDisable(true);

        int i = 0;
        for (MenuItem item : recentItems)
        {
            //add first few items to quick access buttons
            if (i < recentButtons.size())
            {
                Button recentButton = recentButtons.get(i);

                String fileName = items.get(i);
                Tooltip tooltip = new Tooltip(fileName);

                addItemToQuickAccess(fileName, recentButton);
                recentButton.setTooltip(tooltip);
                addContextMenus(recentButton);

                //note: this will still enable the button even if the project does not load properly
                recentButton.setDisable(false);
            }

            //add remaining items under the split menu button
            else
            {
                recentProjectsSplitMenuButton.setDisable(false);
                recentProjectsSplitMenuButton.getItems().add(item);
            }

            i++;
        }
    }

    private static void addContextMenus(@NotNull Labeled control)
    {
        String path = control.getTooltip().getText();
        String projectName = control.getText();

        ContextMenu contextMenu = new ContextMenu();

        MenuItem remove = new MenuItem("Remove from quick access");
        remove.setOnAction(e -> removeReference(path));
        remove.setStyle("-fx-text-fill: #FFFFFF");

        MenuItem openInExplorer = new MenuItem("Open in file explorer...");
        openInExplorer.setOnAction(e ->
        {
            File file = new File(path);
            if (!file.exists())
            {
                ButtonType ok = new ButtonType("OK", ButtonData.CANCEL_CLOSE);
                ButtonType removeProj = new ButtonType("Remove from quick access", ButtonData.YES);

                Alert alert = new Alert(AlertType.NONE,
                    String.format("Project not found: %s\nAttempted path: %s", projectName, path), ok, removeProj);

                ((ButtonBase) alert.getDialogPane().lookupButton(removeProj)).setOnAction(event ->
                    removeReference(path));

                alert.setTitle("Project Not Found");
                alert.show();
                return;
            }

            try
            {
                //would be nice if this highlighted the file as well, but that (browseFileDirectory()) is not supported :/
                Desktop.getDesktop().open(file.getParentFile());
            }
            catch (IOException ioe)
            {
                ExceptionHandling.error("Failed to open project directory", ioe);
            }
        });
        openInExplorer.setStyle("-fx-text-fill: #FFFFFF");

        contextMenu.getItems().addAll(remove, openInExplorer);
        control.setOnContextMenuRequested(e -> contextMenu.show(control, e.getScreenX(), e.getScreenY()));
    }

    private static void removeReference(String fileName)
    {
        List<String> newRecentItems = RecentProjects.getInstance().getRecentProjectFilenames().stream()
            .filter(item -> !item.equals(fileName))
            .collect(Collectors.toList());

        // Write the updated content back to the file
        RecentProjects.getInstance().refreshRecentProjectsFile(newRecentItems);

        RecentProjectsHelper.updateAllControlStructures();
    }

    private static void addItemToQuickAccess(@NotNull String fileName, @NotNull Button recentButton)
    {
        //set project file name
        File projFile = new File(fileName);

        recentButton.setText(projFile.getName());

        //set graphic to ? image if proper thumbnail cannot be found
        recentButton.setGraphic(new ImageView(new Image(new File("question-mark.png").toURI().toString())));
        recentButton.setContentDisplay(ContentDisplay.TOP);

        //get preview image from .k3d file or .ibr file
        setRecentButtonImg(recentButton, projFile);
    }

    private static void setRecentButtonImg(@NotNull Button recentButton, @NotNull File projFile)
    {
        try
        {
            File vsetFile = Global.io().getViewSetFileForProject(projFile);
            ViewSet viewSet = ViewSetReaderFromVSET.getInstance().readFromFile(vsetFile).finish();
            View representativeView = viewSet.getRepresentativeView();
            File thumbnailImageFile = representativeView == null ? null : representativeView.getThumbnailImageFile();

            if (representativeView != null && !thumbnailImageFile.exists())
            {
                thumbnailImageFile = representativeView.tryFindPreviewImageFile();
            }

            if (representativeView != null && (thumbnailImageFile == null || !thumbnailImageFile.exists()))
            {
                thumbnailImageFile = representativeView.tryFindFullResImageFile();
            }

            if (thumbnailImageFile != null && thumbnailImageFile.exists())
            {
                ImageView previewImgView = new ImageView(
                    new Image(thumbnailImageFile.toURI().toString(),
                        true)); /* enable background loading so we don't freeze the builder */

                Platform.runLater(() ->
                {
                    previewImgView.setFitHeight(80);
                    previewImgView.setFitWidth(80);
                    previewImgView.setPreserveRatio(true);

                    // Center image within button
                    StackPane graphic = new StackPane(previewImgView);
                    graphic.setPrefWidth(80);
                    graphic.setPrefHeight(80);
                    graphic.setAlignment(Pos.CENTER);

                    recentButton.setGraphic(graphic);
                });
            }
        }
        catch (IOException e)
        {
            LOG.warn("Could not find preview image for {}", projFile.getName(), e);
        }
    }
}
