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

package kintsugi3d.builder.util;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.WindowSynchronization;
import kintsugi3d.builder.rendering.*;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.ProgressMonitor;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

public final class CLIArgsProcessor
{
    private static final Logger LOG = LoggerFactory.getLogger(CLIArgsProcessor.class);

    private CLIArgsProcessor()
    {
    }

    public static void processArgs(String @NotNull ... args)
    {
        // Load project if requested
        if (args.length >= 1)
        {
             LOG.debug("Args: {}", Arrays.toString(args));
             Global.io().requestLoadExistingProject(new File(args[0])); // Should initialize requestQueue
        }

        // Execute command if requested, using reflection
        if (args.length >= 2)
        {
            try
            {
                Class<?> requestClass = Class.forName(args[1]);
                Method createMethod = requestClass.getDeclaredMethod("create", String[].class);
                if (ProgressMonitoredGraphicsRequest.class.isAssignableFrom(createMethod.getReturnType())
                    && ((createMethod.getModifiers() & (Modifier.PUBLIC | Modifier.STATIC)) == (Modifier.PUBLIC | Modifier.STATIC)))
                {
                    GraphicsRequestQueue requestQueue = Rendering.getRequestQueue();

                    // Add request to the queue
                    requestQueue.addGraphicsRequest((ProgressMonitoredGraphicsRequest) createMethod.invoke(null, (Object[]) args));

                    // Quit after the request finishes
                    // Use ImageBasedGraphicsRequest (rather than GraphicsRequest) so that it gets queued up after the actual request,
                    // once the project has finished loading
                    requestQueue.addBackgroundImageBasedGraphicsRequest(new ImageBasedGraphicsRequest()
                    {
                        @Override
                        public <ContextType extends Context<ContextType>>
                        void executeRequest(@NotNull ReadonlyImageBasedRenderable<ContextType> instance, @NotNull ProgressMonitor monitor)
                        {
                            WindowSynchronization.getInstance().quitWithoutConfirmation();
                        }
                    });
                }
            }
            catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException | InvocationTargetException e)
            {
                LOG.error("Reflection error occurred processing arguments:", e);
            }
        }
    }
}
