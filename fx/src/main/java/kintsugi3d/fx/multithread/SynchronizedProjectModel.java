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

package kintsugi3d.fx.multithread;

import javafx.application.Platform;
import kintsugi3d.builder.core.texture.ImageReplacer;
import kintsugi3d.builder.state.project.ProjectModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.w3c.dom.Document;

import javax.xml.parsers.ParserConfigurationException;
import java.io.File;
import java.util.function.Consumer;

/**
 * Wraps project model for thread safety when accessed from the graphics thread
 * (Platform.runLater needed since setters typically are bound to JavaFX properties)
 */
public class SynchronizedProjectModel implements ProjectModel
{
    public static final String NULL_PROJECT_NAME = "No Project";
    private final @NotNull ProjectModel baseModel;
    private final @NotNull NullableSynchronizedValue<@Nullable File> colorCheckerFile;

    public SynchronizedProjectModel(@NotNull ProjectModel baseModel)
    {
        this.baseModel = baseModel;
        colorCheckerFile = NullableSynchronizedValue.createFromFunctions(baseModel::getColorCheckerFile, baseModel::setColorCheckerFile);
    }

    @Override
    public final void reset(@NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        Platform.runLater(() -> baseModel.reset(finishedCallback, errorCallback));
    }

    @Override
    public final void resetQuiet()
    {
        Platform.runLater(baseModel::resetQuiet);
    }

    @Override
    public final void parseXMLDocument(Document document, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        Platform.runLater(() -> baseModel.parseXMLDocument(document, finishedCallback, errorCallback));
    }

    @Override
    public final Document toXMLDocument() throws ParserConfigurationException
    {
        return baseModel.toXMLDocument();
    }

    @Override
    public final @Nullable File getColorCheckerFile()
    {
        return colorCheckerFile.getValue();
    }

    @Override
    public final void setColorCheckerFile(File colorCheckerFile)
    {
        this.colorCheckerFile.setValue(colorCheckerFile);
    }

    @Override
    public final void error(String message, Throwable e)
    {
        // error() already runs its JavaFX code within a Platform.runLater, so it should be thread-safe.
        baseModel.error(message, e);
    }

    @Override
    public final void warn(String message, Throwable e)
    {
        // warn() already runs its JavaFX code within a Platform.runLater, so it should be thread-safe.
        baseModel.warn(message, e);
    }

    @Override
    public final void cancelled(String message)
    {
        Platform.runLater(() -> baseModel.cancelled(message));
    }

    @Override
    public final void confirm(String title, String header, String message, Runnable onConfirm)
    {
        Platform.runLater(() -> baseModel.confirm(title, header, message, onConfirm));
    }

    @Override
    public final void confirmClose(String text, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        Platform.runLater(() -> baseModel.confirmClose(text, finishedCallback, errorCallback));
    }

    @Override
    public final void requestUserImageReplacement(ImageReplacer imageReplacer)
    {
        Platform.runLater(() -> baseModel.requestUserImageReplacement(imageReplacer));
    }
}
