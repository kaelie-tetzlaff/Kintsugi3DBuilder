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

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import kintsugi3d.builder.preferences.serialization.SettingsModelSerializer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.NoSuchElementException;

@JsonSerialize(as = GeneralSettingsModel.class, using = SettingsModelSerializer.class)
public interface ReadonlyGeneralSettingsModel extends Iterable<Setting>
{
    @Nullable Object getObject(String name);
    <T> @Nullable T get(String name, Class<T> settingType);

    /**
     *
     * @param name
     * @return
     * @throws NoSuchElementException if the setting with the specified name does not exist.
     */
    Class<?> getType(String name);

    /**
     *
     * @param name
     * @return the type if the setting with the specified name exists; null otherwise.
     */
    default @Nullable Class<?> tryGetType(String name)
    {
        try
        {
            return getType(name);
        }
        catch (NoSuchElementException e)
        {
            return null;
        }
    }

    boolean exists(String name);
    boolean shouldSerialize(String name);

    @Override
    @NotNull
    Iterator<Setting> iterator();

    default boolean existsForGet(String name, @NotNull Class<?> settingType)
    {
        return exists(name) && settingType.isAssignableFrom(getType(name));
    }

    <T> @NotNull T getNotNull(String name, @NotNull Class<T> settingType);

    default boolean getBoolean(String name)
    {
        return getNotNull(name, Boolean.class);
    }

    default byte getByte(String name)
    {
        return getNotNull(name, Number.class).byteValue();
    }

    default short getShort(String name)
    {
        return getNotNull(name, Number.class).shortValue();
    }

    default int getInt(String name)
    {
        return getNotNull(name, Number.class).intValue();
    }

    default long getLong(String name)
    {
        return getNotNull(name, Number.class).longValue();
    }

    default float getFloat(String name)
    {
        return getNotNull(name, Number.class).floatValue();
    }

    default double getDouble(String name)
    {
        return getNotNull(name, Number.class).doubleValue();
    }
}
