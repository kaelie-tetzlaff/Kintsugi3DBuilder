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

package kintsugi3d.app.test;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.texture.ImageReplacer;
import kintsugi3d.builder.rendering.BlockingMonitorAuthority;
import kintsugi3d.builder.state.project.*;
import kintsugi3d.fx.controllers.scene.camera.ObservableCameraSettings;
import kintsugi3d.fx.controllers.scene.environment.ObservableEnvironmentSettings;
import kintsugi3d.fx.controllers.scene.lights.ObservableLightGroupSettings;
import kintsugi3d.fx.controllers.scene.lights.ObservableLightSettings;
import kintsugi3d.fx.controllers.scene.object.ObservableObjectPoseSettings;
import kintsugi3d.gl.interactive.DefaultStartableProgressMonitor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public class TestingProjectModel extends ProjectModelBase<SerializableCameraSettings, SerializableEnvironmentSettings,
    SerializableLightGroupSettings<ObservableLightSettings>, ObservableLightSettings, SerializableObjectPoseSettings>
{
    public static final class ErrorMessage
    {
        private final String message;
        private final Throwable throwable;

        private ErrorMessage(String message, Throwable throwable)
        {
            this.message = message;
            this.throwable = throwable;
        }

        public String getMessage()
        {
            return message;
        }

        public Throwable getThrowable()
        {
            return throwable;
        }
    }

    private static final Logger LOG = LoggerFactory.getLogger(TestingProjectModel.class);

    private @Nullable File colorCheckerFile;
    private final List<ErrorMessage> errors = Collections.synchronizedList(new ArrayList<>(1));
    private final List<ErrorMessage> warnings = Collections.synchronizedList(new ArrayList<>(1));
    private final List<SerializableCameraSettings> cameraList = new ArrayList<>(0);
    private final List<SerializableLightGroupSettings<ObservableLightSettings>> lightList = new ArrayList<>(0);
    private final List<SerializableObjectPoseSettings> objectList = new ArrayList<>(0);
    private final List<SerializableEnvironmentSettings> environmentList = new ArrayList<>(0);

    public TestingProjectModel()
    {
        // Register progress monitor.
        BlockingMonitorAuthority.getInstance().addSubMonitor(new DefaultStartableProgressMonitor()
        {
            @Override
            public void fail(Throwable e)
            {
                error("An error occurred during the operation", e);
            }

            @Override
            public void warn(Throwable e)
            {
                TestingProjectModel.this.warn("A potential problem occurred during the operation", e);
            }
        });
    }

    @SuppressWarnings("AssignmentOrReturnOfFieldWithMutableType")
    @Override
    public final @NotNull List<SerializableCameraSettings> getCameraList()
    {
        return cameraList;
    }

    @SuppressWarnings("AssignmentOrReturnOfFieldWithMutableType")
    @Override
    public final @NotNull List<SerializableEnvironmentSettings> getEnvironmentList()
    {
        return environmentList;
    }

    @SuppressWarnings("AssignmentOrReturnOfFieldWithMutableType")
    @Override
    public final @NotNull List<SerializableLightGroupSettings<ObservableLightSettings>> getLightGroupList()
    {
        return lightList;
    }

    @SuppressWarnings("AssignmentOrReturnOfFieldWithMutableType")
    @Override
    public final @NotNull List<SerializableObjectPoseSettings> getObjectPoseList()
    {
        return objectList;
    }

    @Override
    protected final @NotNull SerializableCameraSettings constructCameraSetting()
    {
        return new ObservableCameraSettings();
    }

    @Override
    protected final @NotNull SerializableEnvironmentSettings constructEnvironmentSetting()
    {
        return new ObservableEnvironmentSettings();
    }

    @Override
    protected final @NotNull SerializableLightGroupSettings<ObservableLightSettings> constructLightGroupSetting()
    {
        return new ObservableLightGroupSettings("test");
    }

    @Override
    protected final @NotNull SerializableObjectPoseSettings constructObjectPoseSetting()
    {
        return new ObservableObjectPoseSettings();
    }

    @Override
    public final @Nullable File getColorCheckerFile()
    {
        return colorCheckerFile;
    }

    @Override
    public final void setColorCheckerFile(@Nullable File colorCheckerFile)
    {
        this.colorCheckerFile = colorCheckerFile;
    }

    @Override
    public final void error(String message, Throwable e)
    {
        errors.add(new ErrorMessage(message, e));
        LOG.error(message, e);
    }

    @Override
    public final void warn(String message, Throwable e)
    {
        warnings.add(new ErrorMessage(message, e));
        LOG.warn(message, e);
    }

    @Override
    public void cancelled(String message)
    {
    }

    @Override
    public final void confirm(String title, String header, String message, Runnable onConfirm)
    {
        new Thread(onConfirm).start();
    }

    @Override
    public final void confirmClose(String text, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        Global.io().requestCloseProject(finishedCallback, errorCallback);
    }

    @Override
    public void requestUserImageReplacement(ImageReplacer imageReplacer)
    {
    }

    public final @NotNull List<ErrorMessage> getErrors()
    {
        return Collections.unmodifiableList(errors);
    }

    public final @NotNull List<ErrorMessage> getWarnings()
    {
        return Collections.unmodifiableList(warnings);
    }

    public final void clearErrorsAndWarnings()
    {
        errors.clear();
        warnings.clear();
    }
}
