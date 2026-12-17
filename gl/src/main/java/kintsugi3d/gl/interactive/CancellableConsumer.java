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

package kintsugi3d.gl.interactive;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class CancellableConsumer<T> implements Consumer<T>
{
    private static final Logger LOG = LoggerFactory.getLogger(CancellableConsumer.class);

    private final Consumer<T> consumer;
    private final Consumer<Throwable> cancelCallback;
    private final AtomicBoolean resolved = new AtomicBoolean(false);

    public CancellableConsumer(Consumer<T> consumer, Consumer<Throwable> cancelCallback)
    {
        this.consumer = consumer;
        this.cancelCallback = cancelCallback;
    }

    /**
     * Will be a no-op if already cancelled.
     */
    @Override
    public void accept(T value)
    {
        if (resolved.compareAndSet(false, true))
        {
            consumer.accept(value);
        }
    }

    public void cancel()
    {
        if (resolved.compareAndSet(false, true))
        {
            //noinspection ErrorNotRethrown
            try
            {
                cancelCallback.accept(new UserCancellationException("Request was cancelled before it was started."));
            }
            catch (RuntimeException | AssertionError e)
            {
                LOG.error("Cancellation callback failed.", e);
            }
        }
    }
}
