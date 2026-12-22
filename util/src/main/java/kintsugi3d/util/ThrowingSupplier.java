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

package kintsugi3d.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

@FunctionalInterface
public interface ThrowingSupplier<T>
{
    @SuppressWarnings("RedundantThrows")
    T get() throws Exception;

    default @Nullable T tryGet(T value, @NotNull Consumer<Throwable> errorCallback)
    {
        return tryGet(this, errorCallback);
    }

    static <T> @Nullable T tryGet(@NotNull ThrowingSupplier<T> supplier, @NotNull Consumer<Throwable> errorCallback)
    {
        try
        {
            return supplier.get();
        }
        catch (Exception e)
        {
            errorCallback.accept(e);
            return null;
        }
        catch (AssertionError e)
        {
            errorCallback.accept(e);
            throw e;
        }
    }
}
