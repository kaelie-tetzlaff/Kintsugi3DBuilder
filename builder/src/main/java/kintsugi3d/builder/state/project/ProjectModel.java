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

package kintsugi3d.builder.state.project;

import kintsugi3d.builder.core.texture.ImageReplacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.w3c.dom.Document;

import javax.xml.parsers.ParserConfigurationException;
import java.io.File;
import java.util.function.Consumer;

/**
 * Interface accessible from both the graphics thread and JavaFX for managing project state
 */
public interface ProjectModel
{
    /**
     * Clears everything and populates with defaults, typically for creating a new project.
     * @param finishedCallback
     * @param errorCallback
     */
    void reset(@NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback);

    /**
     * Clears everything and populates with defaults, typically for creating a new project.
     */
    void resetQuiet();

    /**
     * Parses an XML document, typically read from a Kintsugi 3D Builder project file (.k3d) and sets up the lights, camera, etc.
     * @param finishedCallback
     * @param errorCallback
     */
    void parseXMLDocument(Document document, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback);

    /**
     * Converts this project to an XML document that can be saved, typically as a Kintsugi 3D Builder project file (.k3d)
     */
    Document toXMLDocument() throws ParserConfigurationException;

    @Nullable File getColorCheckerFile();
    void setColorCheckerFile(@Nullable File colorCheckerFile);

    /**
     * Logs an error immediately and asynchronously displays an alert to the user.
     * Expected to be thread-safe in all implementations.
     * @param message
     * @param e
     */
    void error(String message, Throwable e);

    /**
     * Logs a warning immediately and asynchronously displays an alert to the user.
     * Expected to be thread-safe in all implementations.
     * @param message
     * @param e
     */
    void warn(String message, Throwable e);

    void cancelled(String message);
    void confirm(String title, String header, String message, Runnable onConfirm);
    void confirmClose(String text, Runnable finishedCallback, Consumer<Throwable> errorCallback);

    void requestUserImageReplacement(ImageReplacer imageReplacer);
}
