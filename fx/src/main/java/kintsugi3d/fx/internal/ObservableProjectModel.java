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

package kintsugi3d.fx.internal;

import javafx.application.Platform;
import javafx.beans.binding.BooleanExpression;
import javafx.beans.binding.IntegerExpression;
import javafx.beans.binding.StringExpression;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.EventHandler;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.texture.ImageReplacer;
import kintsugi3d.builder.io.IO;
import kintsugi3d.builder.state.project.ProjectModelBase;
import kintsugi3d.fx.controllers.scene.camera.ObservableCameraSettings;
import kintsugi3d.fx.controllers.scene.environment.ObservableEnvironmentSettings;
import kintsugi3d.fx.controllers.scene.lights.ObservableLightGroupSettings;
import kintsugi3d.fx.controllers.scene.lights.ObservableLightSettings;
import kintsugi3d.fx.controllers.scene.object.ObservableObjectPoseSettings;
import kintsugi3d.fx.core.ExceptionHandling;
import kintsugi3d.fx.core.ExperienceManager;
import kintsugi3d.fx.core.FrontendIO;
import kintsugi3d.fx.experience.ReplaceImage;
import kintsugi3d.fx.util.StaticUtilities;
import kintsugi3d.gl.vecmath.Vector3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.function.Consumer;

/**
 * Project model with all the JavaFX properties and bindings.
 */
public class ObservableProjectModel extends ProjectModelBase<
    ObservableCameraSettings, ObservableEnvironmentSettings, ObservableLightGroupSettings,
    ObservableLightSettings, ObservableObjectPoseSettings>
{
    private static final Logger LOG = LoggerFactory.getLogger(ObservableProjectModel.class);

    private final ObservableList<ObservableCameraSettings> cameraList =
        FXCollections.observableList(Collections.synchronizedList(new ArrayList<>(16)));
    private final ObservableList<ObservableEnvironmentSettings> environmentList =
        FXCollections.observableList(Collections.synchronizedList(new ArrayList<>(16)));
    private final ObservableList<ObservableLightGroupSettings> lightGroupList =
        FXCollections.observableList(Collections.synchronizedList(new ArrayList<>(16)));
    private final ObservableList<ObservableObjectPoseSettings> objectPoseList =
        FXCollections.observableList(Collections.synchronizedList(new ArrayList<>(16)));

    private final ObjectProperty<File> colorCheckerFile = new SimpleObjectProperty<>();

    private final BooleanProperty projectOpen = new SimpleBooleanProperty(false);
    private final StringProperty projectName = new SimpleStringProperty(NULL_PROJECT_NAME);
    private final BooleanProperty projectLoaded = new SimpleBooleanProperty();
    private final BooleanProperty projectProcessed = new SimpleBooleanProperty();
    private final IntegerProperty processedTextureWidth = new SimpleIntegerProperty();
    private final IntegerProperty processedTextureHeight = new SimpleIntegerProperty();
    private final ObjectProperty<Vector3> modelSize = new SimpleObjectProperty<>(new Vector3(1));

    private final ObjectProperty<EventHandler<ProcessingCompleteEvent>> onProcessingComplete = new SimpleObjectProperty<>();

    @Override
    @SuppressWarnings("ReturnOfCollectionOrArrayField")
    public final @NotNull ObservableList<ObservableCameraSettings> getCameraList()
    {
        return cameraList;
    }

    @Override
    @SuppressWarnings("ReturnOfCollectionOrArrayField")
    public final @NotNull ObservableList<ObservableEnvironmentSettings> getEnvironmentList()
    {
        return environmentList;
    }

    @Override
    @SuppressWarnings("ReturnOfCollectionOrArrayField")
    public final @NotNull ObservableList<ObservableLightGroupSettings> getLightGroupList()
    {
        return lightGroupList;
    }

    @Override
    @SuppressWarnings("ReturnOfCollectionOrArrayField")
    public final @NotNull ObservableList<ObservableObjectPoseSettings> getObjectPoseList()
    {
        return objectPoseList;
    }

    @Override
    protected final @NotNull ObservableCameraSettings constructCameraSetting()
    {
        return new ObservableCameraSettings();
    }

    @Override
    protected final @NotNull ObservableEnvironmentSettings constructEnvironmentSetting()
    {
        return new ObservableEnvironmentSettings();
    }

    @Override
    protected final @NotNull ObservableLightGroupSettings constructLightGroupSetting()
    {
        return new ObservableLightGroupSettings();
    }

    @Override
    protected final @NotNull ObservableObjectPoseSettings constructObjectPoseSetting()
    {
        return new ObservableObjectPoseSettings();
    }

    public final EventHandler<ProcessingCompleteEvent> getOnProcessingComplete()
    {
        return onProcessingComplete.get();
    }

    public final void setOnProcessingComplete(EventHandler<ProcessingCompleteEvent> onProcessingComplete)
    {
        this.onProcessingComplete.set(onProcessingComplete);
    }

    @Override
    public final File getColorCheckerFile()
    {
        return colorCheckerFile.get();
    }

    @Override
    public final void setColorCheckerFile(@Nullable File colorCheckerFile)
    {
        this.colorCheckerFile.set(colorCheckerFile);
    }

    public final boolean isProjectOpen()
    {
        return projectOpen.get();
    }

    private void setProjectOpen(boolean projectOpen)
    {
        this.projectOpen.set(projectOpen);
    }

    public final @NotNull BooleanExpression getProjectOpenProperty()
    {
        return projectOpen;
    }

    public final String getProjectName()
    {
        return projectName.get();
    }

    private void setProjectName(String projectName)
    {
        this.projectName.set(projectName);
    }

    public final @NotNull StringExpression getProjectNameProperty()
    {
        return projectName;
    }

    public final boolean isProjectLoaded()
    {
        return projectLoaded.get();
    }

    private void setProjectLoaded(boolean projectLoaded)
    {
        this.projectLoaded.set(projectLoaded);
    }

    public final @NotNull BooleanExpression getProjectLoadedProperty()
    {
        return projectLoaded;
    }

    public final boolean isProjectProcessed()
    {
        return projectProcessed.get();
    }

    private void setProjectProcessed(boolean projectProcessed)
    {
        this.projectProcessed.set(projectProcessed);
    }

    public final @NotNull BooleanExpression getProjectProcessedProperty()
    {
        return projectProcessed;
    }

    public final int getProcessedTextureWidth()
    {
        return processedTextureWidth.get();
    }

    public final int getProcessedTextureHeight()
    {
        return processedTextureHeight.get();
    }

    private void setProcessedTextureWidth(int processedTextureWidth)
    {
        this.processedTextureWidth.set(processedTextureWidth);
    }

    private void setProcessedTextureHeight(int processedTextureHeight)
    {
        this.processedTextureHeight.set(processedTextureHeight);
    }

    public final @NotNull IntegerExpression getProcessedTextureWidthProperty()
    {
        return processedTextureWidth;
    }

    public final @NotNull IntegerExpression getProcessedTextureHeightProperty()
    {
        return processedTextureHeight;
    }

    public final Vector3 getModelSize()
    {
        return modelSize.get();
    }

    private void setModelSize(Vector3 modelSize)
    {
        this.modelSize.set(modelSize);
    }

    public final @NotNull ObjectProperty<Vector3> getModelSizeProperty()
    {
        return modelSize;
    }

    private void notifyProcessingComplete()
    {
        onProcessingComplete.get().handle(new ProcessingCompleteEvent());
    }

    @Override
    public final void error(String message, @NotNull Throwable e)
    {
        ExceptionHandling.error(message, e);
    }

    @Override
    public final void warn(String message, @NotNull Throwable e)
    {
        ExceptionHandling.warn(message, e);
    }

    @Override
    public final void cancelled(String message)
    {
        Alert alert = new Alert(AlertType.INFORMATION, message);
        alert.setTitle("Cancelled");
        alert.setHeaderText("Cancelled");
        alert.show();
    }

    @Override
    public final void confirm(String title, String header, String message, @NotNull Runnable onConfirm)
    {
        // Temp solution -- will eventually create a custom modal.
        Dialog<ButtonType> alert = StaticUtilities.createConfirmDialog(message);
        alert.setTitle(title);
        alert.setHeaderText(header);
        var result = alert.showAndWait();

        if (result.isPresent() && result.get().equals(ButtonType.OK))
        {
            onConfirm.run();
        }
    }

    @Override
    public final void confirmClose(String text, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        if (FrontendIO.confirmClose(text))
        {
            Global.io().requestCloseProject(finishedCallback, errorCallback);
        }
    }

    @Override
    public final void requestUserImageReplacement(ImageReplacer imageReplacer)
    {
        ReplaceImage replaceImage = ExperienceManager.getInstance().getExperience(
            ExperienceManager.REPLACE_IMAGE, ReplaceImage.class);
        if (replaceImage != null)
        {
            replaceImage.setData(imageReplacer);
            replaceImage.tryOpen();
        }
        else
        {
            LOG.error("Failed to open image replacement modal.");
        }
    }

    public final void registerIOListeners()
    {
        IO io = Global.io();

        io.projectOpenedListeners().register(event ->
            Platform.runLater(() ->
            {
                setProjectOpen(true);
                setProjectName(event.projectName);
            }));

        io.projectSavedListeners().register(event ->
            Platform.runLater(() -> setProjectName(event.projectName)));

        io.projectClosedListeners().register(event ->
            Platform.runLater(() ->
            {
                setProjectOpen(false);
                setProjectName(NULL_PROJECT_NAME);
                setProjectLoaded(false);
                setProjectProcessed(false);
                setProcessedTextureWidth(0);
                setProcessedTextureWidth(0);
                setModelSize(new Vector3(1.0f));
            }));

        io.projectLoadedListeners().register(event ->
            Platform.runLater(() ->
            {
                setProjectLoaded(true);
                setModelSize(event.getModelSize());
            }));

        io.projectProcessedListeners().register(event ->
            Platform.runLater(() ->
            {
                setProjectProcessed(true);
                setProcessedTextureWidth(event.textureWidth);
                setProcessedTextureHeight(event.textureHeight);
                notifyProcessingComplete();
            }));
    }
}
