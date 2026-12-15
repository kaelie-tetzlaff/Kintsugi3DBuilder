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

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import kintsugi3d.builder.preferences.serialization.SettingsModelDeserializer;
import kintsugi3d.builder.preferences.serialization.SettingsModelSerializer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Pattern;

@JsonSerialize(as = GeneralSettingsModel.class, using = SettingsModelSerializer.class)
@JsonDeserialize(as = GeneralSettingsModel.class, using = SettingsModelDeserializer.class)
public interface GeneralSettingsModel extends ReadonlyGeneralSettingsModel
{
    Pattern SPACER_PATTERN = Pattern.compile("[-_]");

    /**
     * Convert to lowercase and removes hyphens and underscores to get the canonical name of a setting.
     * @param argName
     * @return
     */
    static @NotNull String getCanonicalName(String argName)
    {
        return SPACER_PATTERN.matcher(argName.toLowerCase(Locale.ROOT)).replaceAll("");
    }

    <T> void set(String name, @Nullable T value);
    void copyAllFrom(ReadonlyGeneralSettingsModel other);

    void createSetting(String name, Class<?> type, @Nullable Object initialValue, boolean serialize);

    default void createSetting(String name, Class<?> type, @Nullable Object initialValue)
    {
        createSetting(name, type, initialValue, false);
    }

    default void createBooleanSetting(String name, boolean initialValue)
    {
        createBooleanSetting(name, initialValue, false);
    }

    default void createNumericSetting(String name, Number initialValue)
    {
        createNumericSetting(name, initialValue, false);
    }

    default void createObjectSetting(String name, Object initialValue)
    {
        createObjectSetting(name, initialValue, false);
    }

    default void createBooleanSetting(String name, boolean initialValue, boolean serialize)
    {
        createSetting(name, Boolean.class, initialValue, serialize);
    }

    default void createNumericSetting(String name, Number initialValue, boolean serialize)
    {
        createSetting(name, Number.class, initialValue, serialize);
    }

    default void createObjectSetting(String name, @Nullable Object initialValue, boolean serialize)
    {
        createSetting(name, initialValue == null ? Object.class : initialValue.getClass(), initialValue, serialize);
    }

    void copyFrom(ReadonlyGeneralSettingsModel other, Collection<String> settingNames);

    void copyFrom(ReadonlyGeneralSettingsModel other, String... settingNames);

    default boolean existsForSet(String name, @NotNull Class<?> settingType)
    {
        return exists(name) && getType(name).isAssignableFrom(settingType);
    }
}
