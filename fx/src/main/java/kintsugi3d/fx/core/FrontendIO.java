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
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.stage.Window;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.io.IO;
import kintsugi3d.builder.io.RecentProjects;
import kintsugi3d.builder.rendering.BlockingMonitorAuthority;
import kintsugi3d.fx.experience.CreateProject;
import kintsugi3d.fx.util.StaticUtilities;
import kintsugi3d.gl.interactive.DefaultProgressMonitor;
import kintsugi3d.gl.interactive.DefaultStartableProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

public final class FrontendIO
{
    private static final FrontendIO INSTANCE = new FrontendIO();
    public static final String FAILED_TO_FIND_CANCEL_BUTTON = "Failed to find cancel button.";

    private FileChooser projectFileChooser;

    public static FrontendIO getInstance()
    {
        return INSTANCE;
    }

    public static void initialize()
    {
        // Try to initialize file chooser in advance of when it will be needed.
        Platform.runLater(INSTANCE::getProjectFileChooserSafe);

        // Register progress monitor.
        BlockingMonitorAuthority.getInstance().addSubMonitor(new DefaultStartableProgressMonitor()
        {
            @Override
            public void cancelComplete(UserCancellationException e)
            {
                Platform.runLater(() ->
                {
                    Alert alert = new Alert(AlertType.INFORMATION, "The operation was cancelled.");
                    alert.setTitle("Cancelled");
                    alert.setHeaderText("Cancelled");
                    alert.show();
                });
            }

            @Override
            public void fail(@NotNull Throwable e)
            {
                ExceptionHandling.error("An error occurred during the operation", e);
            }

            @Override
            public void warn(@NotNull Throwable e)
            {
                ExceptionHandling.warn("A potential problem occurred during the operation", e);
            }
        });
    }

    private FileChooser getProjectFileChooserSafe()
    {
        if (projectFileChooser == null)
        {
            projectFileChooser = new FileChooser();
        }

        projectFileChooser.setInitialDirectory(RecentProjects.getInstance().getMostRecentDirectory());

        return projectFileChooser;
    }

    private FrontendIO()
    {
    }

    public static boolean confirmClose(String text)
    {
        if (Global.io().isProjectOpen())
        {
            Dialog<ButtonType> confirmation = StaticUtilities.createConfirmDialog(
                "If you click OK, any unsaved changes to the current project will be lost.");
            confirmation.setTitle("Close Project?");
            confirmation.setHeaderText(text);

            //TODO: apply dark mode to popups
            return confirmation.showAndWait()
                .filter(Predicate.isEqual(ButtonType.OK))
                .isPresent();
        }
        else
        {
            return true;
        }
    }

    private static @NotNull CreateProject getCreateProjectExperience()
    {
        return Objects.requireNonNull(ExperienceManager.getInstance().getExperience(ExperienceManager.CREATE_PROJECT, CreateProject.class),
            "Could not find create project experience.");
    }

    static boolean isCreateProjectWindowOpen()
    {
        return getCreateProjectExperience().isOpen();
    }

    public static void createProject(Window parentWindow)
    {
        if (!confirmClose("Are you sure you want to create a new project?"))
        {
            return;
        }

        getCreateProjectExperience().tryOpen();
    }

    public static void hotSwap(Window parentWindow)
    {
        getCreateProjectExperience().tryOpenHotSwap();
    }

    public void openProject(Window parentWindow)
    {
        if (confirmClose("Are you sure you want to open another project?"))
        {
            FileChooser fileChooser = getProjectFileChooserSafe();
            fileChooser.setTitle("Open project");
            projectFileChooser.getExtensionFilters().clear();
            projectFileChooser.getExtensionFilters().add(new ExtensionFilter("Full projects", "*.k3d", "*.ibr"));
            projectFileChooser.getExtensionFilters().add(new ExtensionFilter("Standalone view sets", "*.vset"));
            File selectedFile = fileChooser.showOpenDialog(parentWindow);
            if (selectedFile != null)
            {
                //opens project and also updates the recently opened files list
                Global.io().requestLoadExistingProject(selectedFile);
            }
        }
    }

    public static void openProjectFromFile(File file)
    {
        if (confirmClose("Are you sure you want to open another project?"))
        {
            Global.io().requestLoadExistingProject(file);
        }
    }

    /**
     * Saves the project.
     * Does not need to run on the JavaFX thread.
     *
     * @param parentWindow
     */
    public void saveProject(Window parentWindow)
    {
        saveProject(Global.io().getProjectFile(), parentWindow);
    }

    /**
     * Saves the project.
     * Does not need to run on the JavaFX thread.
     *
     * @param parentWindow
     */
    private void saveProject(@Nullable File projectFile, Window parentWindow)
    {
        if (projectFile == null)
        {
            saveProjectAs(parentWindow);
        }
        else
        {
            try
            {
                Global.io().saveProject(projectFile, new DefaultProgressMonitor(),
                    () ->
                    {
                        // Display message when all textures have been saved on graphics thread.
                        // TODO: MAKE PRETTIER, LOOK INTO NULL SAFETY
                        // TODO should this be changed to an observer pattern?
                        Platform.runLater(() ->
                        {
                            Dialog<ButtonType> saveInfo = new Alert(AlertType.INFORMATION,
                                "Save Complete!");
                            saveInfo.setTitle("Save successful");
                            saveInfo.setHeaderText(projectFile.getName());
                            saveInfo.show();
                        });
                    },
                FrontendIO::saveError);
            }
            catch (RuntimeException | IOException e)
            {
                saveError(e);
            }
        }
    }

    private static void saveError(@NotNull Throwable e)
    {
        ExceptionHandling.error("An error occurred saving project", e);
    }

    /**
     * Should NOT run on the JavaFX thread otherwise it will deadlock while waiting for the save dialog.
     * @param parentWindow
     */
    public File showSaveProjectDialog(Window parentWindow)
    {
        FileChooser fileChooser = getProjectFileChooserSafe();
        fileChooser.setTitle("Save project");
        projectFileChooser.getExtensionFilters().clear();
        projectFileChooser.getExtensionFilters().add(new ExtensionFilter("Full projects", "*.k3d"));
        projectFileChooser.getExtensionFilters().add(new ExtensionFilter("Standalone view sets", "*.vset"));
        fileChooser.setSelectedExtensionFilter(fileChooser.getExtensionFilters().get(0));

        IO io = Global.io();
        File projectFile = io.getProjectFile();
        File vsetFile = io.getViewSetFile();

        if (projectFile != null && !Objects.equals(projectFile, vsetFile))
        {
            fileChooser.setInitialFileName(projectFile.getName());
            fileChooser.setInitialDirectory(projectFile.getParentFile());
        }
        else if (vsetFile != null)
        {
            fileChooser.setInitialFileName("");
            fileChooser.setInitialDirectory(vsetFile.getParentFile());
        }

        AtomicBoolean complete = new AtomicBoolean(false);
        AtomicReference<File> selectedFile = new AtomicReference<>(null);

        if (Platform.isFxApplicationThread())
        {
            // If already on the JavaFX application thread, just open the dialog here to avoid deadlock
            selectedFile.set(fileChooser.showSaveDialog(parentWindow));
            complete.set(true);
        }
        else
        {
            // On MacOS, the save dialog needs to run on JavaFX thread, so use Platform.runLater if not already on that thread.
            Platform.runLater(() ->
            {
                selectedFile.set(fileChooser.showSaveDialog(parentWindow));
                complete.set(true);
            });

            while (!complete.get())
            {
                Thread.onSpinWait();
            }
        }

        return selectedFile.get();
    }

    /**
     * Prompts the user for a project name and saves the project.
     * Blocks the thread while waiting for user input; does not need to be run on the JavaFX thread.
     * <p>
     * NOTE: After "Save As", view set will share the same UUID as the original project,
     * including the preview resolution images and specular fit cache in the user's AppData folder.
     * Not sure if this is a feature or a bug -- so long as the view set doesn't change, this will reduce
     * the footprint on the user's hard drive.  But problems could happen if the ability to modify the
     * actual views (add / remove view) later on down the road.
     *
     * @param parentWindow
     */
    public void saveProjectAs(Window parentWindow)
    {
        File selectedFile = showSaveProjectDialog(parentWindow);

        if (selectedFile != null)
        {
            saveProject(selectedFile, parentWindow);
        }
    }

    public static void closeProject()
    {
        if (confirmClose("Are you sure you want to close the current project?"))
        {
            Global.io().requestCloseProject();
        }
    }
}
