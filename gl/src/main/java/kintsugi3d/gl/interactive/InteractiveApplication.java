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

import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;

public class InteractiveApplication
{
    private static final Logger LOG = LoggerFactory.getLogger(InteractiveApplication.class);
    private final @NotNull List<EventPollable> pollables;
    private final @NotNull List<Refreshable> refreshables;

    private double fpsCap = Double.POSITIVE_INFINITY;

    private static final boolean FPS_COUNTER = false;

    public InteractiveApplication(EventPollable pollable, Refreshable refreshable)
    {
        pollables = new ArrayList<>(16);
        pollables.add(pollable);
        refreshables = new ArrayList<>(16);
        refreshables.add(refreshable);
    }

    /**
     * Must be called before run().
     * @param pollable
     */
    public final void addPollable(EventPollable pollable)
    {
        pollables.add(pollable);
    }

    /**
     * Must be called before run().
     * @param refreshable
     */
    public final void addRefreshable(Refreshable refreshable)
    {
        refreshables.add(refreshable);
    }

    public final void run() throws InitializationException
    {
        try
        {
            for (Refreshable refreshable : refreshables)
            {
                refreshable.initialize();
            }
        }
        catch (InitializationException e)
        {
            terminateAllRefreshables();
            throw e;
        }

        Date startTimestamp = new Date();
        Date timestampA = startTimestamp;
        LOG.info("Main loop started.");
        boolean shouldTerminate = false;
        long refreshTime = 0;
        long pollingTime = 0;

        long lastSecond = startTimestamp.getTime();
        int frames = 0;

        while (!shouldTerminate)
        {
            long frameTime = 0;

            for (Refreshable refreshable : refreshables)
            {
                try
                {
                    refreshable.refresh();
                }
                catch(RuntimeException e)
                {
                    LOG.error("Runtime error occurred", e);
                }
                catch (Error e)
                {
                    LOG.error("Runtime error occurred", e);
                    //noinspection ProhibitedExceptionThrown
                    throw e;
                }
            }
            Date timestampB = new Date();
            refreshTime += timestampB.getTime() - timestampA.getTime();
            frameTime += timestampB.getTime() - timestampA.getTime();
            for (EventPollable poller : pollables)
            {
                try
                {
                    poller.pollEvents();
                    shouldTerminate = shouldTerminate || poller.shouldTerminate();
                }
                catch(RuntimeException e)
                {
                    LOG.error("An error occurred while polling events", e);
                }
                catch (Error e)
                {
                    LOG.error("An error occurred while polling events", e);
                    //noinspection ProhibitedExceptionThrown
                    throw e;
                }
            }
            timestampA = new Date();
            pollingTime += timestampA.getTime() - timestampB.getTime();
            frameTime += timestampA.getTime() - timestampB.getTime();

            if (FPS_COUNTER)
            {
                if (timestampA.getTime() - lastSecond > 1000)
                {
                    LOG.info("FPS: {}", frames);
                    lastSecond = timestampA.getTime();
                    frames = 0;
                }
                else
                {
                    frames++;
                }
            }

            // Sleep if necessary to not exceed the fps cap
            double minFrameTime = 1000.0 / fpsCap;
            if (frameTime < minFrameTime)
            {
                try
                {
                    Thread.sleep(Math.round(minFrameTime - frameTime));
                }
                catch (InterruptedException e)
                {
                    LOG.warn("Interrupted while waiting for min frame delta", e);
                }
            }
        }

        LOG.info("Main loop terminated.");
        LOG.info("Total time elapsed: {} milliseconds", timestampA.getTime() - startTimestamp.getTime());
        LOG.info("Time spent polling for events: {} milliseconds", pollingTime);
        LOG.info("Time spent on refreshes: {} milliseconds", refreshTime);

        terminateAllRefreshables();
    }

    private void terminateAllRefreshables()
    {
        for (Refreshable refreshable : refreshables)
        {
            try
            {
                refreshable.terminate();
            }
            catch(RuntimeException e)
            {
                LOG.error("Error terminating refreshable", e);
            }
            catch (Error e)
            {
                LOG.error("Error terminating refreshable", e);
                //noinspection ProhibitedExceptionThrown
                throw e;
            }
        }
    }

    public static void runSimultaneous(@NotNull Iterable<InteractiveApplication> apps) throws InitializationException
    {
        Collection<InteractiveApplication> activeApps = new ArrayList<>(16);

        try
        {
            for (InteractiveApplication app : apps)
            {
                for (Refreshable refreshable : app.refreshables)
                {
                    refreshable.initialize();
                }
                activeApps.add(app);
            }
        }
        catch (InitializationException e)
        {
            for (InteractiveApplication app : apps)
            {
                app.terminateAllRefreshables();
            }
            throw e;
        }

        while(!activeApps.isEmpty())
        {
            Collection<InteractiveApplication> appsToTerminate = new ArrayList<>(16);
            for (InteractiveApplication app : activeApps)
            {
                boolean shouldTerminate = false;
                for (EventPollable poller : app.pollables)
                {
                    try
                    {
                        shouldTerminate = shouldTerminate || poller.shouldTerminate();
                    }
                    catch(RuntimeException e)
                    {
                        LOG.error("An error occurred", e);
                    }
                    catch (Error e)
                    {
                        LOG.error("An error occurred", e);
                        //noinspection ProhibitedExceptionThrown
                        throw e;
                    }
                }

                if (shouldTerminate)
                {
                    appsToTerminate.add(app);
                }
            }
            for (InteractiveApplication app : appsToTerminate)
            {
                for (Refreshable refreshable : app.refreshables)
                {
                    try
                    {
                        refreshable.terminate();
                    }
                    catch(RuntimeException e)
                    {
                        LOG.error("An error has occurred", e);
                    }
                    catch (Error e)
                    {
                        LOG.error("An error has occurred", e);
                        //noinspection ProhibitedExceptionThrown
                        throw e;
                    }
                }
            }
            activeApps.removeAll(appsToTerminate);

            for (InteractiveApplication app : activeApps)
            {
                for (Refreshable refreshable : app.refreshables)
                {
                    try
                    {
                        refreshable.refresh();
                    }
                    catch(RuntimeException e)
                    {
                        LOG.error("An error has occurred", e);
                    }
                    catch (Error e)
                    {
                        LOG.error("An error has occurred", e);
                        //noinspection ProhibitedExceptionThrown
                        throw e;
                    }
                }
            }

            for (InteractiveApplication app : activeApps)
            {
                for (EventPollable poller : app.pollables)
                {
                    try
                    {
                        poller.pollEvents();
                    }
                    catch(RuntimeException e)
                    {
                        LOG.error("An error has occurred", e);
                    }
                    catch (Error e)
                    {
                        LOG.error("An error has occurred", e);
                        //noinspection ProhibitedExceptionThrown
                        throw e;
                    }
                }
            }
        }
    }

    public final double getFPSCap()
    {
        return fpsCap;
    }

    public final void setFPSCap(double fpsCap)
    {
        this.fpsCap = fpsCap;
    }
}
