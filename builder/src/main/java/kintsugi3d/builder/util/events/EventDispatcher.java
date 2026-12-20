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

package kintsugi3d.builder.util.events;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.function.BiConsumer;

public class EventDispatcher<ListenerType, EventType> implements EventListeners<ListenerType>
{
    private static final Logger LOG = LoggerFactory.getLogger(EventDispatcher.class);

    private final Collection<ListenerType> listeners = Collections.synchronizedList(new ArrayList<>(1));
    private final BiConsumer<ListenerType, EventType> notifyMethod;

    public EventDispatcher(BiConsumer<ListenerType, EventType> notifyMethod)
    {
        this.notifyMethod = notifyMethod;
    }

    @Override
    public final void register(ListenerType listener)
    {
        listeners.add(listener);
    }

    @Override
    public final void unregister(ListenerType listener)
    {
        listeners.remove(listener);
    }

    public final void notify(EventType event)
    {
        Collection<ListenerType> listenersCopy;
        synchronized(listeners)
        {
            listenersCopy = new ArrayList<>(listeners);
        }

        for (ListenerType listener : listenersCopy)
        {
            //noinspection ErrorNotRethrown
            try
            {
                notifyMethod.accept(listener, event);
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error(e.getMessage(), e);
            }
        }
    }
}
