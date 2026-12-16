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
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ExceptionHandling
{
    private static final Logger LOG = LoggerFactory.getLogger(ExceptionHandling.class);

    private ExceptionHandling()
    {
    }

    public static void error(String message, @NotNull Throwable e)
    {
        LOG.error("{}: {}", message, e, e);
        showAlert(message, e);
    }

    public static void warn(String message, @NotNull Throwable e)
    {
        LOG.warn("{}: {}", message, e, e);
        showAlert(message, e);
    }

    private static void showAlert(String title, @NotNull Throwable e)
    {
        try
        {
            Platform.runLater(() ->
            {
                ButtonType ok = new ButtonType("OK", ButtonData.CANCEL_CLOSE);
                ButtonType showLog = new ButtonType("Show Log", ButtonData.LEFT);
                Alert alert = new Alert(AlertType.NONE,
                    String.format("See the log for more info.\n\n%s", e.getMessage()), ok, showLog);
                alert.setHeaderText(title);
                alert.setResizable(true); // Error messages may get long.
                ((ButtonBase) alert.getDialogPane().lookupButton(showLog)).setOnAction(
                    event -> ExperienceManager.getInstance().getExperience(ExperienceManager.LOG).tryOpen());
                    alert.show();
            });
        }
        catch (IllegalStateException ex)
        {
            LOG.error("Error: {}", ex.getMessage());
        }
    }
}
