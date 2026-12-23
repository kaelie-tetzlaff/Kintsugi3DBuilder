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

package kintsugi3d.builder.state.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;

public class SimpleGeneralSettingsModel extends GeneralSettingsModelBase
{
    private final Map<String, Setting> settingMap = new HashMap<>(32);

    @Override
    public final Class<?> getType(String name)
    {
        if (exists(name))
        {
            return settingMap.get(GeneralSettingsModel.getCanonicalName(name)).getType();
        }

        throw new NoSuchElementException("No setting called \"" + name + " exists");
    }

    @Override
    public final boolean exists(String name)
    {
        return settingMap.containsKey(GeneralSettingsModel.getCanonicalName(name));
    }

    @Override
    public final boolean shouldSerialize(String name)
    {
        if (exists(name))
        {
            return settingMap.get(GeneralSettingsModel.getCanonicalName(name)).shouldSerialize();
        }

        return false;
    }

    @Override
    public final @NotNull Iterator<Setting> iterator()
    {
        return settingMap.values().iterator();
    }

    @Override
    protected final @Nullable Object getUnchecked(String name)
    {
        return settingMap.get(GeneralSettingsModel.getCanonicalName(name)).getValue();
    }

    @Override
    protected final void setUnchecked(String name, @Nullable Object value)
    {
        //noinspection DataFlowIssue
        settingMap.compute(GeneralSettingsModel.getCanonicalName(name), (n, old) ->
            new GeneralSetting(old.getName(), old.getType(), value, old.shouldSerialize()));
    }

    @Override
    public final void createSetting(String name, Class<?> type, @Nullable Object initialValue, boolean serialize)
    {
        settingMap.put(GeneralSettingsModel.getCanonicalName(name), new GeneralSetting(name, type, initialValue, serialize));
    }

}
