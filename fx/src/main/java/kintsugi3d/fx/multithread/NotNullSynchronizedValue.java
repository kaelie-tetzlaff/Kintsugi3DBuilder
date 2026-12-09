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
import javafx.beans.value.WritableValue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

public final class NotNullSynchronizedValue<T> implements WritableValue<@NotNull T>
{
    private boolean overridePresent;
    private @Nullable T override;
    private final @NotNull Supplier<@NotNull T> getter;
    private final @NotNull Consumer<@NotNull T> setter;
    private final @NotNull Object lock = new Object();

    public static <T> @NotNull NotNullSynchronizedValue<@NotNull T> createFromFunctions(
        @NotNull Supplier<@NotNull T> getter, @NotNull Consumer<@NotNull T> setter)
    {
        return new NotNullSynchronizedValue<>(getter, setter);
    }

    private NotNullSynchronizedValue(@NotNull Supplier<@NotNull T> getter, @NotNull Consumer<@NotNull T> setter)
    {
        this.getter = getter;
        this.setter = setter;
    }

    @Override
    public @NotNull T getValue()
    {
        synchronized (lock)
        {
            return overridePresent && override != null ? override : getter.get();
        }
    }

    @Override
    public void setValue(@NotNull T value)
    {
        synchronized (lock)
        {
            override = value;
            overridePresent = true;
        }

        Platform.runLater(() ->
        {
            synchronized (lock)
            {
                if (overridePresent && override != null)
                {
                    try
                    {
                        setter.accept(override);
                    }
                    finally
                    {
                        overridePresent = false;
                    }
                }
            }
        });
    }
}