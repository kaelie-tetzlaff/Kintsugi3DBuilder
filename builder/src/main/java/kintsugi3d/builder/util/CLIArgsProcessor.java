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
import kintsugi3d.builder.fit.SpecularFitRequest;
import kintsugi3d.builder.rendering.*;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.ProgressMonitor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

public final class CLIArgsProcessor
{
    private static final Logger LOG = LoggerFactory.getLogger(CLIArgsProcessor.class);
    
    private static final CLIArgsProcessor INSTANCE = new CLIArgsProcessor();

    private static final String REQUEST_ARG = "--request";
    private static final String PROCESS_TEXTURES_ARG = "--process-textures";
    private static final String BATCH_ARG = "--batch";

    private final List<File> projectsToLoad = new ArrayList<>(1);
    private final Collection<Runnable> requestMethods = new ArrayList<>(1);

    /**
     * For space-style arguments
     */
    private @Nullable Arg pendingArg;

    private boolean batch;

    private CLIArgsProcessor()
    {
    }
    
    public static CLIArgsProcessor getInstance()
    {
        return INSTANCE;
    }

    private static final class Arg
    {
        final String name;
        final Consumer<String> valueConsumer;

        private Arg(String name, Consumer<String> valueConsumer)
        {
            this.name = name;
            this.valueConsumer = valueConsumer;
        }

        void accept(String value)
        {
            valueConsumer.accept(value);
        }
    }

    public void processArgs(String @NotNull ... args)
    {
        if (args.length >= 1)
        {
            LOG.debug("Args: {}", Arrays.toString(args));
            
            // Make sure lists are empty.
            projectsToLoad.clear();
            requestMethods.clear();
            pendingArg = null;
            
            for (String arg : args)
            {
                if (arg.startsWith("--"))
                {
                    // Clear any previous pending arg.
                    if (pendingArg != null)
                    {
                        LOG.warn("Argument {} was not given a value and will be ignored.", pendingArg.name);
                        pendingArg = null; // clear any previously pending arg, which becomes a no-op.
                    }

                    if (arg.startsWith(REQUEST_ARG))
                    {
                        processArg(REQUEST_ARG, arg, this::handleRequestArg);
                    }
                    else if (PROCESS_TEXTURES_ARG.equals(arg))
                    {
                        // Simple imperative flag -- no value processing needed.
                        requestMethods.add(() ->
                        {
                            GraphicsRequestQueue requestQueue = Rendering.getRequestQueue();
                            requestQueue.addTextureReplacementGraphicsRequest(SpecularFitRequest.createBasisAndTexturesOptimizationRequest());
                        });
                    }
                    else if (BATCH_ARG.equals(arg))
                    {
                        batch = true;
                    }
                    else
                    {
                        LOG.warn("Argument {} was not recognized and will be ignored.", arg);
                    }
                }
                else if (pendingArg != null)
                {
                    pendingArg.accept(arg);
                    pendingArg = null;
                }
                else
                {
                    projectsToLoad.add(new File(arg));
                }
            }

            // TODO process all projects and request options
            Global.io().requestLoadExistingProject(projectsToLoad.get(0));
        }
    }

    private static void requestCloseProject()
    {
        Global.io().closeProject();
    }

    private static void requestCloseApp() throws IllegalAccessException, InvocationTargetException
    {
        GraphicsRequestQueue requestQueue = Rendering.getRequestQueue();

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

    private void processArg(String argKey, String fullArg, Consumer<String> argProcessor)
    {
        if (fullArg.startsWith(String.format("%s=", argKey)))
        {
            argProcessor.accept(fullArg.substring(argKey.length() + 1));
        }
        else if (argKey.equals(fullArg))
        {
            pendingArg = new Arg(fullArg, argProcessor);
        }
    }

    private void handleRequestArg(String requestClassName)
    {
        GraphicsRequestQueue requestQueue = Rendering.getRequestQueue();

        try
        {
            Class<?> requestClass = Class.forName(requestClassName);
            Method createMethod = requestClass.getDeclaredMethod("create");
            if (ProgressMonitoredGraphicsRequest.class.isAssignableFrom(createMethod.getReturnType())
                && ((createMethod.getModifiers() & (Modifier.PUBLIC | Modifier.STATIC)) == (Modifier.PUBLIC | Modifier.STATIC)))
            {
                requestMethods.add(() ->
                {
                    try
                    {
                        //noinspection ConfusingArgumentToVarargsMethod
                        requestQueue.addGraphicsRequest((ProgressMonitoredGraphicsRequest) createMethod.invoke(null, null));
                    }
                    catch (IllegalAccessException | InvocationTargetException e)
                    {
                        LOG.error("Error running request {}.", requestClassName, e);
                    }
                });
            }
        }
        catch (ClassNotFoundException | NoSuchMethodException e)
        {
            LOG.error("Error occurred while processing --request argument.", e);
        }
    }

}
