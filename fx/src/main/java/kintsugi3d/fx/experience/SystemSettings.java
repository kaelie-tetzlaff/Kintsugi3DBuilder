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

package kintsugi3d.fx.experience;

import kintsugi3d.fx.controllers.modals.systemsettings.SystemSettingsController;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Objects;

public class SystemSettings extends ExperienceBase
{
    public static final String CACHE = "Cache Settings";
    public static final String LIGHTING = "Lighting Settings";
    public static final String PHOTO_PROJECTION = "Photo Projection Settings";
    public static final String SYSTEM_MEMORY = "System Memory Settings";
    public static final String VISUAL = "Visual Settings";
    public static final String EXTERNAL_APPLICATION = "External Application Settings";

    private @Nullable SystemSettingsController controller;

    @Override
    public final @NotNull String getName()
    {
        return "System Settings";
    }

    @Override
    protected final void open() throws IOException
    {
        @NotNull SystemSettingsController newController = openModal("/fxml/modals/systemsettings/SystemSettings.fxml");
        controller = newController;
        controller.initializeSettingsPages(getParentWindow(), getState());
    }

    public final void tryOpen(String pageName)
    {
        tryOpen();
        Objects.requireNonNull(controller, "Settings modal has not been initialized.").selectPage(pageName);
    }
}
