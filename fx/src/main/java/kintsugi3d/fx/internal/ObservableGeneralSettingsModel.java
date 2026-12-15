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

import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.Property;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import kintsugi3d.builder.state.settings.GeneralSettingsModel;
import kintsugi3d.builder.state.settings.GeneralSettingsModelBase;
import kintsugi3d.builder.state.settings.Setting;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.NoSuchElementException;

public class ObservableGeneralSettingsModel extends GeneralSettingsModelBase implements ReadonlyObservableGeneralSettingsModel
{
    private static final class TypedProperty implements Property<Object>
    {
        private final @NotNull ObjectProperty<Object> base;
        private final Class<?> type;
        private final boolean serialize;

        private TypedProperty(@Nullable Object initialValue, Class<?> type, boolean serialize)
        {
            base = new SimpleObjectProperty<>(initialValue);
            this.type = type;
            this.serialize = serialize;
        }

        Class<?> getType()
        {
            return type;
        }

        boolean shouldSerialize()
        {
            return serialize;
        }

        @Override
        public void bind(ObservableValue<?> observable)
        {
            base.bind(observable);
        }

        @Override
        public void unbind()
        {
            base.unbind();
        }

        @Override
        public boolean isBound()
        {
            return base.isBound();
        }

        @Override
        public void bindBidirectional(Property<Object> other)
        {
            base.bindBidirectional(other);
        }

        @Override
        public void unbindBidirectional(Property<Object> other)
        {
            base.unbindBidirectional(other);
        }

        @Override
        public Object getBean()
        {
            return base.getBean();
        }

        @Override
        public String getName()
        {
            return base.getName();
        }

        @Override
        public void addListener(ChangeListener<? super Object> listener)
        {
            base.addListener(listener);
        }

        @Override
        public void removeListener(ChangeListener<? super Object> listener)
        {
            base.removeListener(listener);
        }

        @Override
        public Object getValue()
        {
            return base.getValue();
        }

        @Override
        public void addListener(InvalidationListener listener)
        {
            base.addListener(listener);
        }

        @Override
        public void removeListener(InvalidationListener listener)
        {
            base.removeListener(listener);
        }

        @Override
        public void setValue(@Nullable Object value)
        {
            base.setValue(value);
        }
    }

    private final Map<String, TypedProperty> settingsMap = new HashMap<>(32);

    private static class ObservableSetting implements Setting
    {
        private final Entry<String, TypedProperty> nextEntry;

        ObservableSetting(Entry<String, TypedProperty> nextEntry)
        {
            this.nextEntry = nextEntry;
        }

        @Override
        public final String getName()
        {
            return nextEntry.getKey();
        }

        @Override
        public final Class<?> getType()
        {
            return nextEntry.getValue().getType();
        }

        @Override
        public final Object getValue()
        {
            return nextEntry.getValue().getValue();
        }

        @Override
        public final boolean shouldSerialize()
        {
            return nextEntry.getValue().shouldSerialize();
        }
    }

    @Override
    protected final Object getUnchecked(String name)
    {
        return settingsMap.get(GeneralSettingsModel.getCanonicalName(name)).getValue();
    }

    @Override
    protected final void setUnchecked(String name, @Nullable Object value)
    {
        settingsMap.get(GeneralSettingsModel.getCanonicalName(name)).setValue(value);
    }

    @Override
    public final Class<?> getType(String name)
    {
        String canonicalName = GeneralSettingsModel.getCanonicalName(name);
        if (exists(canonicalName))
        {
            return settingsMap.get(canonicalName).getType();
        }
        else
        {
            throw new NoSuchElementException("No setting called \"" + name + " exists");
        }
    }

    @Override
    public final boolean exists(String name)
    {
        return settingsMap.containsKey(GeneralSettingsModel.getCanonicalName(name));
    }

    @Override
    public final boolean shouldSerialize(String name)
    {
        String canonicalName = GeneralSettingsModel.getCanonicalName(name);
        if (exists(canonicalName))
        {
            return settingsMap.get(canonicalName).shouldSerialize();
        }

        return false;
    }

    @Override
    public final @NotNull Iterator<Setting> iterator()
    {
        return new SettingsIterator(settingsMap.entrySet().iterator());
    }

    @Override
    public final @NotNull Observable getObservable(String name)
    {
        return getObjectProperty(name, Object.class);
    }

    @Override
    public final @NotNull Property<Boolean> getBooleanProperty(String name)
    {
        return getObjectProperty(name, Boolean.class);
    }

    @Override
    public final @NotNull Property<Number> getNumericProperty(String name)
    {
        return getObjectProperty(name, Number.class);
    }

    @SuppressWarnings("unchecked")
    @Override
    public final <T> @NotNull Property<T> getObjectProperty(String name, @NotNull Class<T> settingType)
    {
        String canonicalName = GeneralSettingsModel.getCanonicalName(name);
        if (settingsMap.containsKey(canonicalName))
        {
            TypedProperty entry = settingsMap.get(canonicalName);
            if (settingType.isAssignableFrom(entry.getType()))
            {
                return (Property<T>) entry;
            }
        }

        throw new NoSuchElementException("No setting called \"" + name + " exists of type " + settingType);
    }

    @Override
    public final void createSetting(String name, @NotNull Class<?> type, @Nullable Object initialValue, boolean serialize)
    {
        String canonicalName = GeneralSettingsModel.getCanonicalName(name);
        if(settingsMap.containsKey(canonicalName))
        {
            // Set value to new initialValue if it already exists.
            // Note: this will not change whether serialize was set.
            TypedProperty entry = settingsMap.get(canonicalName);
            if (type.isAssignableFrom(entry.getType()))
            {
                setUnchecked(canonicalName, initialValue);
            }
        }
        else
        {
            settingsMap.put(canonicalName, new TypedProperty(initialValue, type, serialize));
        }
    }

    private static class SettingsIterator implements Iterator<Setting>
    {
        private final Iterator<Entry<String, TypedProperty>> innerIterator;

        SettingsIterator(Iterator<Entry<String, TypedProperty>> innerIterator)
        {
            this.innerIterator = innerIterator;
        }

        @Override
        public final boolean hasNext()
        {
            return innerIterator.hasNext();
        }

        @Override
        public final @NotNull Setting next()
        {
            Entry<String, TypedProperty> nextEntry = innerIterator.next();

            return new ObservableSetting(nextEntry);
        }
    }
}