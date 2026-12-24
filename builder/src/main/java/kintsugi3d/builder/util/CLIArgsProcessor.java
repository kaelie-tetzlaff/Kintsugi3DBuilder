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
import kintsugi3d.builder.io.ViewSetLoadOptions;
import kintsugi3d.builder.io.metashape.MetashapeChunk;
import kintsugi3d.builder.io.metashape.MetashapeDocument;
import kintsugi3d.builder.io.metashape.MetashapeModel;
import kintsugi3d.builder.rendering.BlockingMonitorAuthority;
import kintsugi3d.builder.rendering.GraphicsRequestQueue;
import kintsugi3d.builder.rendering.ProgressMonitoredGraphicsRequest;
import kintsugi3d.builder.rendering.Rendering;
import kintsugi3d.builder.state.settings.DefaultSettings;
import kintsugi3d.builder.state.settings.GeneralSettingsModel;
import kintsugi3d.builder.state.settings.ReadonlyGeneralSettingsModel;
import kintsugi3d.builder.state.settings.SimpleGeneralSettingsModel;
import kintsugi3d.util.ThrowingRunnable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public final class CLIArgsProcessor
{
    private static final Logger LOG = LoggerFactory.getLogger(CLIArgsProcessor.class);
    
    private static final CLIArgsProcessor INSTANCE = new CLIArgsProcessor();

    private static final String RENDER_ARG = "--render";
    private static final String PROCESS_TEXTURES_ARG = "--process-textures";
    private static final String BACKGROUND_ARG = "--background";
    private static final String OUTPUT_ARG = "--output";
    private static final String MESH_ARG = "--mesh";
    private static final String PHOTOS_ARG = "--photos";
    private static final String MASKS_ARG = "--masks";
    private static final String NO_MASKS_ARG = "--no-masks";
    private static final String NO_UNDISTORTION_ARG = "--no-undistortion";
    private static final String METASHAPE_CHUNK_ARG = "--metashape-chunk";
    private static final String METASHAPE_CHUNK_ID_ARG = "--metashape-chunk-id";
    private static final String METASHAPE_MODEL_ARG = "--metashape-model";
    private static final String METASHAPE_MODEL_ID_ARG = "--metashape-model-id";

    private final GeneralSettingsModel globalSettings = getGlobalSettings();
    private final GeneralSettingsModel projectSettings = getProjectSettings();

    private final Map<String, Object> globalSettingsOverrides = new HashMap<>(1);
    private final Map<String, Object> projectSettingsOverrides = new HashMap<>(1);

    private final List<File> inputFiles = new ArrayList<>(1);
    private final List<File> outputFiles = new ArrayList<>(1);

    /**
     * NOTE: projectRoot and supportingFilesDirectory should be set automatically when importing.
     */
    private final ViewSetLoadOptions loadOptions = new ViewSetLoadOptions();

    private final List<BiConsumer<Runnable, Consumer<Throwable>>> requestMethods = new ArrayList<>(1);

    private String metashapeChunk;
    private Integer metashapeChunkID;
    private String metashapeModel;
    private Integer metashapeModelID;

    private boolean masksEnabled = true;

    /**
     * For space-style arguments
     */
    private @Nullable String pendingArg;

    private boolean background;

    private CLIArgsProcessor()
    {
        loadOptions.getMainDirectories().setFullResImagesNeedUndistort(true);
    }

    public static CLIArgsProcessor getInstance()
    {
        return INSTANCE;
    }

    private static @NotNull GeneralSettingsModel getGlobalSettings()
    {
        // Get directory of recognized settings.
        GeneralSettingsModel globalSettings = new SimpleGeneralSettingsModel();
        DefaultSettings.applyGlobalDefaults(globalSettings);
        return globalSettings;
    }

    private static @NotNull GeneralSettingsModel getProjectSettings()
    {
        GeneralSettingsModel projectSettings = new SimpleGeneralSettingsModel();
        DefaultSettings.applyProjectDefaults(projectSettings);
        return projectSettings;
    }

    public void processArgs(String @NotNull ... args)
    {
        if (args.length >= 1)
        {
            LOG.debug("Args: {}", Arrays.toString(args));

            // Reset state -- make sure lists are empty.
            inputFiles.clear();
            outputFiles.clear();
            requestMethods.clear();
            pendingArg = null;

            // Convert the linear sequence of tokens into registered settings (including bare flags, typically resolved as booleans)
            // Also build a list of input files (positional arguments).
            for (String arg : args)
            {
                if (arg.startsWith("--"))
                {
                    // Check for an incomplete option that was anticipating a value that never arrived.
                    if (pendingArg != null)
                    {
                        LOG.warn(
                            "Argument {} was awaiting a value, but the next argument {} was another option.  The previous argument will be ignored.",
                            pendingArg, arg);
                        pendingArg = null; // clear any previously pending arg just in case.
                    }

                    // Now process the current arg
                    processArg(arg);
                }
                else if (pendingArg != null)
                {
                    // Handle the second half of a key-value pair separated by whitespace.
                    // pendingArg technically is prefixed by "--", but registerOption will handle that implicitly via getCanonicalName()
                    // (which removes all hyphens and underscores).
                    registerOption(pendingArg, arg);
                    pendingArg = null;
                }
                else
                {
                    // Positional arg -- just an input file.
                    inputFiles.add(new File(arg));
                }
            }

            // Apply global settings
            globalSettingsOverrides.forEach(Global.state().getSettingsModel()::set);

            validateOutputFiles();

            // Recursively builds the chain of tasks to run and returns it as a Runnable.
            getFirstTask().run();
        }
    }

    private void validateOutputFiles()
    {
        if (outputFiles.isEmpty())
        {
            // If no output files were specified, just use the input files as the output files.
            outputFiles.addAll(inputFiles.stream()
                .map(inputFile ->
                {
                    String inputFilePath = inputFile.getAbsolutePath();
                    if (inputFilePath.endsWith(".k3d") || inputFilePath.endsWith(".vset"))
                    {
                        // .k3d and .vset filenames pass through unchanged.
                        return inputFile;
                    }
                    else
                    {
                        // Other files will have a derivative .k3d project created based on the input file's name.
                        int lastDotIndex = inputFilePath.lastIndexOf('.');
                        if (lastDotIndex >= 0)
                        {
                            return new File(inputFilePath.substring(0, lastDotIndex) + ".k3d");
                        }
                        else
                        {
                            // No file extension, just append .k3d to the end of the filename.
                            return new File(inputFilePath + ".k3d");
                        }
                    }
                })
                .collect(Collectors.toList()));

            LOG.info("No output files specified; using default output files.");
            for (int i = 0; i < inputFiles.size(); ++i)
            {
                LOG.info("Input file: {} -> Output file: {}", inputFiles.get(i), outputFiles.get(i));
            }
        }
        else if (outputFiles.size() != inputFiles.size())
        {
            // If the number of output files doesn't match the number of input files,
            // terminate and do not attempt to recover so that projects are not generated with mismatched contents.
            throw new IllegalArgumentException(String.format(
                "The number of output files must match the number of input files. Input files found: %d. Output files found: %d",
                inputFiles.size(), outputFiles.size()));
        }
        else
        {
            LOG.info("{} input and output file pairs specified.", inputFiles.size());
            for (int i = 0; i < inputFiles.size(); ++i)
            {
                LOG.info("Input file: {} -> Output file: {}", inputFiles.get(i), outputFiles.get(i));
            }
        }
    }

    private void processArg(String fullArg)
    {
        int splitIndex = fullArg.indexOf('=');
        if (splitIndex >= 0)
        {
            // Just split around the first = and let registerOption take care of the rest.
            // Don't strip off "--" so that log messages display consistently with space-separated arguments.
            // (registerOption handles removing all separator characters)
            String argName = fullArg.substring(0, splitIndex);
            String argValue = fullArg.substring(splitIndex + 1);
            registerOption(argName, argValue);
        }
        else
        {
            // There are three possible outcomes from looking for the option in each settings model:
            // 1. The option is not recognized -- no-op.
            // 2. The option is recognized as a boolean setting -- register it as a bare option and don't wait for another arg.
            // 3. The option is recognized as a non-boolean setting -- wait for the next arg to be the value.
            // If an option is not recognized by either settings model, we want to log a warning.
            // It is acceptable for one model to recognize a settings as a boolean setting and the other model to recognize it
            // as a non-boolean setting.  In that case, we will wait for the next arg to be the value for the non-boolean setting.

            boolean globalFound = tryHandleBareOption(fullArg, globalSettings, globalSettingsOverrides);
            boolean projectFound = tryHandleBareOption(fullArg, projectSettings, projectSettingsOverrides);

            // Handle special cases
            boolean specialFound = tryHandleSpecialBooleanOptions(fullArg, null);

            // If both global and project settings recognizes a bare boolean setting, we won't wait to consume another arg.
            if (!globalFound && !projectFound && !specialFound)
            {
                logUnrecognizedArg(fullArg);
            }
        }
    }

    private boolean tryHandleBareOption(String arg, ReadonlyGeneralSettingsModel settings, Map<String, Object> settingsOverrides)
    {
        String canonicalName = GeneralSettingsModel.getCanonicalName(arg);
        Class<?> type = settings.tryGetType(canonicalName);
        
        if (Boolean.class.equals(type)) // Boolean setting
        {
            acceptSetting(canonicalName, arg, true, settingsOverrides);
            return true;
        }
        else
        {
            // Try the negated form of the option (for boolean settings only)
            if (arg.startsWith("--no-"))
            {
                String argNameNegated = arg.substring(5);
                String canonicalNameNegated = GeneralSettingsModel.getCanonicalName(argNameNegated);
                Class<?> negatedType = settings.tryGetType(canonicalNameNegated);

                if (Boolean.class.equals(negatedType))
                {
                    acceptSetting(canonicalNameNegated, String.format("--%s", argNameNegated), false, settingsOverrides);
                    return true;
                }
            }

            if (type != null) // Non-boolean setting
            {
                // Found a recognized setting, and it's not a boolean.
                // Wait for the next arg to be the value.
                pendingArg = arg;
                return true;
            }
            else
            {
                // Setting not found
                return false;
            }
        }
    }

    private boolean tryHandleSpecialBooleanOptions(String arg, @Nullable String value)
    {
        boolean isTrue = value == null || Boolean.parseBoolean(value);
        if (PROCESS_TEXTURES_ARG.equals(arg) && isTrue)
        {
            logSetting(arg, value);

            // Simple imperative flag -- no further value processing needed.
            requestMethods.add((finishedCallback, errorCallback) ->
            {
                GraphicsRequestQueue requestQueue = Rendering.getRequestQueue();
                requestQueue.addTextureReplacementGraphicsRequest(
                    SpecularFitRequest.createBasisAndTexturesOptimizationRequest(), finishedCallback, errorCallback);
            });
            return true;
        }
        else if (BACKGROUND_ARG.equals(arg) && isTrue)
        {
            logSetting(arg, value);
            background = true;
            return true;
        }
        else if (NO_UNDISTORTION_ARG.equals(arg))
        {
            loadOptions.getMainDirectories().setFullResImagesNeedUndistort(false);
            return true;
        }
        else if (NO_MASKS_ARG.equals(arg))
        {
            loadOptions.setMasksDirectory(null);
            masksEnabled = false;
            return true;
        }
        else
        {
            return false;
        }
    }

    private void registerOption(String argName, @Nullable String argValue)
    {
        boolean globalOptionRegistered = tryHandleOption(argName, argValue, globalSettings, globalSettingsOverrides);
        boolean specialOptionRegistered = tryHandleOption(argName, argValue, projectSettings, projectSettingsOverrides);

        // Handle special cases.
        // Boolean only works here if the RHS of the = parses to "true" according to parseBoolean().
        // This is just for options formatted like --option=true or --option=false.
        // Bare options (like --option) are handled in tryHandleBareOption().
        boolean booleanOptionRegistered = Boolean.parseBoolean(argValue) && tryHandleSpecialBooleanOptions(argName, argValue);
        if (!booleanOptionRegistered)
        {
            // Render export not fully implemented, see TODO comment below.
//            if (RENDER_ARG.equals(argName))
//            {
//                tryHandleArgValue(argName, argValue, this::handleRenderArg);
//            }
//            else
            if (OUTPUT_ARG.equals(argName))
            {
                tryHandleArgValue(argName, argValue, value -> outputFiles.add(new File(value)));
            }
            else if (MESH_ARG.equals(argName))
            {
                tryHandleArgValue(argName, argValue, value -> loadOptions.setGeometryFile(new File(value)));
            }
            else if (PHOTOS_ARG.equals(argName))
            {
                tryHandleArgValue(argName, argValue, value -> loadOptions.getMainDirectories().setFullResImageDirectory(new File(value)));
            }
            else if (MASKS_ARG.equals(argName))
            {
                masksEnabled = true;
                tryHandleArgValue(argName, argValue, value -> loadOptions.setMasksDirectory(new File(value)));
            }
            else if (METASHAPE_MODEL_ARG.equals(argName))
            {
                tryHandleArgValue(argName, argValue, value -> metashapeModel = value);
            }
            else if (METASHAPE_MODEL_ID_ARG.equals(argName))
            {
                tryHandleIntegerArgValue(argName, argValue, intValue -> metashapeModelID = intValue);
            }
            else if (METASHAPE_CHUNK_ARG.equals(argName))
            {
                tryHandleArgValue(argName, argValue, value -> metashapeChunk = value);
            }
            else if (METASHAPE_CHUNK_ID_ARG.equals(argName))
            {
                tryHandleIntegerArgValue(argName, argValue, intValue -> metashapeChunkID = intValue);
            }
            else if (!globalOptionRegistered && !specialOptionRegistered)
            {
                logUnrecognizedArg(argName);
            }
        }
    }

    private static void tryHandleIntegerArgValue(String argName, @Nullable String argValue, Consumer<Integer> intHandler)
    {
        tryHandleArgValue(argName, argValue,
            value -> intHandler.accept(Objects.requireNonNull(
                NumberHelper.tryNextNumber(new Scanner(value)),
                String.format("Could not parse as an integer for setting %s: %s", argName, value)
            ).intValue()));
    }

    private static void tryHandleArgValue(String argName, @Nullable String argValue, Consumer<String> argHandler)
    {
        if (argValue != null)
        {
            logSetting(argName, argValue);
            argHandler.accept(argValue);
        }
        else
        {
            logMissingValue(OUTPUT_ARG);
        }
    }

    private static boolean tryHandleOption(
        String argName, @Nullable String argValue, ReadonlyGeneralSettingsModel settings, Map<String, Object> settingsOverrides)
    {
        String canonicalName = GeneralSettingsModel.getCanonicalName(argName);

        Class<?> type = settings.tryGetType(canonicalName);
        if (type != null)
        {
            if (argValue == null)
            {
                logMissingValue(argName);
            }
            else if (String.class.equals(type))
            {
                acceptSetting(canonicalName, argName, argValue, settingsOverrides);
            }
            else if (Number.class.isAssignableFrom(type))
            {
                // Must be a number.
                Scanner scanner = new Scanner(argValue);
                Number number = NumberHelper.tryNextNumber(scanner);
                @SuppressWarnings("unchecked")
                Number convertedValue = NumberHelper.convertNumber(number, (Class<? extends Number>) type);

                if (convertedValue != null)
                {
                    acceptSetting(canonicalName, argName, convertedValue, settingsOverrides);
                }
                else if (number != null)
                {
                    logWrongType(argName, type, number);
                }
                else
                {
                    LOG.warn(
                        "Argument {} was expected to be numeric, but the value \"{}\" could not be parsed as any numeric type.  The option will be ignored.",
                        argName, argValue);
                }
            }
            else if (type.isEnum())
            {
                try
                {
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    Enum<?> enumValue = NumberHelper.parseEnum(argValue, (Class<? extends Enum>) type);
                    acceptSetting(canonicalName, argName, enumValue, settingsOverrides);
                }
                catch (IllegalArgumentException e)
                {
                    logWrongType(argName, type, argValue);
                }
            }
            else if (Boolean.class.equals(type))
            {
                // Boolean only works here if the RHS of the = parses to "true" according to parseBoolean().
                boolean value = Boolean.parseBoolean(argValue);
                acceptSetting(canonicalName, argName, value, settingsOverrides);
                
                if (!value && !"false".equalsIgnoreCase(argValue))
                {
                    LOG.warn(
                        "Value \"{}\" was interpreted as \"false\" for option {} when parsed as a boolean.  This may not have been what was intended.",
                        argValue, argName);
                }
            }
            else
            {
                LOG.warn(
                    "Argument {} was expected to be of type {}, but that type is not supported via command-line args.  The option will be ignored.",
                    argName, type.getSimpleName());
            }

            // Even if assignment failed, the return value of this method is just whether the option was recognized.
            // All paths within this method where the option was recognized have already logged failure,
            // so the calling site only needs to log if the option was not recognized at all.
            return true;
        }
        else
        {
            // Setting not found
            return false;
        }
    }

    private static void acceptSetting(
        @NotNull String canonicalName, @NotNull String argName, @Nullable Object value, @NotNull Map<String, Object> settingsOverrides)
    {
        logSetting(argName, value);
        settingsOverrides.put(canonicalName, value);
    }

    private static void logSetting(@NotNull String argName, @Nullable Object value)
    {
        LOG.info("Recognized setting: {} = {}", argName, value);
    }

    // TODO this isn't quite right since it actually opens a render export dialog and isn't fully non-interactive.
    // TODO It also isn't set up yet to handle bare --render with an option specified as a positional argument.
    private void handleRenderArg(String requestClassName)
    {
        try
        {
            Class<?> requestClass = Class.forName(requestClassName);
            Method createMethod = requestClass.getDeclaredMethod("create");
            if (ProgressMonitoredGraphicsRequest.class.isAssignableFrom(createMethod.getReturnType())
                && ((createMethod.getModifiers() & (Modifier.PUBLIC | Modifier.STATIC)) == (Modifier.PUBLIC | Modifier.STATIC)))
            {
                requestMethods.add((finishedCallback, errorCallback) ->
                {
                    //noinspection OverlyBroadCatchBlock,ErrorNotRethrown
                    try
                    {
                        //noinspection ConfusingArgumentToVarargsMethod
                        Rendering.getRequestQueue().addGraphicsRequest(
                            (ProgressMonitoredGraphicsRequest) createMethod.invoke(null, null), finishedCallback, errorCallback);
                    }
                    catch (IllegalAccessException | InvocationTargetException | RuntimeException | AssertionError e)
                    {
                        LOG.error("Error running request {}.", requestClassName, e);
                        errorCallback.accept(e);
                    }
                });
            }
        }
        catch (ClassNotFoundException | NoSuchMethodException e)
        {
            LOG.error("Error occurred while processing {} argument.", RENDER_ARG, e);
        }
    }

    private @NotNull Runnable getFirstTask()
    {
        return getNextTask(null, inputFiles, outputFiles, requestMethods);
    }

    private Runnable getNextTask(
        @Nullable File loadedProject, @NotNull List<File> remainingInputFiles, @NotNull List<File> remainingOutputFiles,
        @NotNull List<BiConsumer<Runnable, Consumer<Throwable>>> remainingRequestMethods)
    {
        if (loadedProject == null)
        {
            if (remainingInputFiles.isEmpty())
            {
                // No more projects to load.
                return () ->
                {
                    logComplete();

                    if (background)
                    {
                        WindowSynchronization.getInstance().quitWithoutConfirmation();
                    }
                };
            }
            else
            {
                // Load the current project and recursively set up follow-up requests.
                List<File> newRemainingInputFiles = remainingInputFiles.subList(1, remainingInputFiles.size());
                List<File> newRemainingOutputFiles = remainingOutputFiles.subList(1, remainingOutputFiles.size());
                return () -> loadDynamic(remainingInputFiles.get(0), remainingOutputFiles.get(0),
                    // Run all request methods.
                    getNextTask(remainingInputFiles.get(0), newRemainingInputFiles, newRemainingOutputFiles, remainingRequestMethods),
                    // Load did not succeed: log the error and skip ahead to the next project.
                    e -> handleError(e,
                        getNextTask(null, newRemainingInputFiles, newRemainingOutputFiles, remainingRequestMethods)));
            }
        }
        else if (remainingRequestMethods.isEmpty())
        {
            if (!background && remainingInputFiles.isEmpty())
            {
                // No more projects to load; since we're not in background mode, just keep the final project open.
                return CLIArgsProcessor::logComplete;
            }
            else
            {
                // No more requests to set up.
                return () -> Global.io().requestCloseProject(
                    // Close succeeded; move ahead to the next project and reset the list of request methods.
                    getNextTask(null, remainingInputFiles, remainingOutputFiles, requestMethods),
                    // Close failed; log the error and terminate.
                    e -> handleError(e, () -> LOG.error("Project could not be closed; terminating command-line processing.")));
            }
        }
        else
        {
            // Setup the next request and recursively set up follow-up requests.
            List<BiConsumer<Runnable, Consumer<Throwable>>> newRemainingRequestMethods =
                remainingRequestMethods.subList(1, remainingRequestMethods.size());
            return () -> remainingRequestMethods.get(0).accept(
                // Request succeeded; run the next request method.
                getNextTask(loadedProject, remainingInputFiles, remainingOutputFiles, newRemainingRequestMethods),
                // Request failed; log the error and move on to the next request method.
                e -> handleError(e,
                    getNextTask(loadedProject, remainingInputFiles, remainingOutputFiles, newRemainingRequestMethods)));
        }
    }

    private void applyProjectSettings(Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        GeneralSettingsModel currentProjectSettings = Global.io().getLoadedViewSet().getProjectSettings();

        // Special case for when infinite light source changed -> need to recalibrate light intensity.
        Object infiniteLightSourcesOverride = projectSettingsOverrides.get(
            GeneralSettingsModel.getCanonicalName("infiniteLightSources"));
        boolean needsRecalibration = infiniteLightSourcesOverride != null &&
            !infiniteLightSourcesOverride.equals(
                currentProjectSettings.get("infiniteLightSources", Boolean.class));

        // Load succeeded
        // Apply project settings to the loaded project.
        projectSettingsOverrides.forEach(currentProjectSettings::set);

        if (needsRecalibration)
        {
            // If recalibration fails, treat it the same as if the load failed.
            // On success, proceed to the next task that would have been run if recalibration wasn't needed.
            Global.io().recalibrateLightIntensity(finishedCallback, errorCallback);
        }
        else
        {
            finishedCallback.run();
        }
    }

    private void loadDynamic(File inputFile, File outputFile, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        String filenameLowerCase = inputFile.getName().toLowerCase(Locale.ROOT);
        if (filenameLowerCase.endsWith(".k3d") || filenameLowerCase.endsWith(".vset"))
        {
            if (loadOptions.getGeometryFile() != null)
            {
                LOG.warn("Loading an existing project with a different mesh specified via --mesh=<mesh file> is not currently supported.  The mesh specified will be ignored.");
            }

            // Load the project
            Global.io().requestLoadExistingProject(inputFile, () ->
                // Then apply project settings
                applyProjectSettings(() ->
                    // Then save the project to the output file.
                    BlockingMonitorAuthority.getInstance().startOrStage(
                        requestMonitor -> ThrowingRunnable.tryRun(() ->
                            // finishedCallback runs after save project is complete.
                            Global.io().saveProject(outputFile, requestMonitor, finishedCallback, errorCallback), errorCallback),
                        errorCallback, false),
                    errorCallback),
                errorCallback);
        }
        else if (filenameLowerCase.endsWith(".xml") || filenameLowerCase.endsWith(".csv"))
        {
            if (loadOptions.getGeometryFile() == null)
            {
                throw new IllegalArgumentException(
                    "Tried to import a cameras file with no mesh specified.  Use --mesh=<mesh file> to specify the mesh file to use.");
            }
            else
            {
                // Load the project (which implicitly saves the project).
                Global.io().requestLoadFromLooseFiles(outputFile, inputFile, loadOptions,
                    // Then apply project settings, then run finishedCallback.
                    () -> applyProjectSettings(finishedCallback, errorCallback), errorCallback);
            }
        }
        else if (filenameLowerCase.endsWith(".psx"))
        {
            requestMetashapeLoad(inputFile, outputFile, finishedCallback, errorCallback);
        }
        else
        {
            LOG.error("Input file {} is not a recognized file type.", inputFile);
            errorCallback.accept(new IllegalArgumentException(
                String.format("Input file %s is not a recognized project file type.", inputFile)));
        }
    }

    private void requestMetashapeLoad(File inputFile, File outputFile, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        if (loadOptions.getGeometryFile() != null)
        {
            LOG.warn("Loading a Metashape project with an external mesh specified via --mesh=<mesh file> is not currently supported.  The mesh specified will be ignored.");
        }

        if (!loadOptions.getMainDirectories().doesFullResImagesNeedUndistort())
        {
            LOG.warn("Loading a Metashape project with --no-undistortion specified is not currently supported and is likely not what was intended.  The option will be ignored.");
        }

        // Determine Metashape model.
        MetashapeDocument document = new MetashapeDocument(inputFile);
        MetashapeChunk chunk = resolveMetashapeChunk(inputFile, document);
        MetashapeModel model = resolveMetashapeModel(inputFile, chunk);

        File fullResOverride = loadOptions.getMainDirectories().getFullResImageDirectory();
        if (fullResOverride != null)
        {
            if (fullResOverride.exists() && fullResOverride.isDirectory())
            {
                model.getLoadPreferences().setFullResOverride(fullResOverride);
            }
            else
            {
                LOG.warn(
                    "Photos directory specified via --photos does not exist or is not a directory.  The override will be ignored.  Specified directory: {}",
                    fullResOverride);
            }
        }

        chunk.setMasksEnabled(masksEnabled);
        if (masksEnabled)
        {
            File masksOverride = loadOptions.getMasksDirectory();
            if (masksOverride != null)
            {
                if (masksOverride.exists() && masksOverride.isDirectory())
                {
                    chunk.setMasksDirectoryOverride(masksOverride);
                }
                else
                {
                    LOG.warn(
                        "Masks directory specified via --masks does not exist or is not a directory.  The override will be ignored.  Specified directory: {}",
                        masksOverride);
                }
            }
        }

        // Load the project (which implicitly saves the project).
        Global.io().requestLoadFromMetashapeModel(outputFile, model,
            // Then apply project settings, then run finishedCallback.
            () -> applyProjectSettings(finishedCallback, errorCallback), errorCallback);
    }

    private @NotNull MetashapeChunk resolveMetashapeChunk(File inputFile, MetashapeDocument document)
    {
        MetashapeChunk chunk = null;

        if (metashapeChunkID != null)
        {
            if (metashapeChunk != null && !metashapeChunk.isEmpty())
            {
                LOG.warn("Both --metashape-chunk and --metashape-chunk-id were specified.  The chunk ID will take precedence.");
            }

            chunk = document.getChunks().stream()
                .filter(c -> Objects.equals(c.getID(), metashapeChunkID))
                .findFirst().orElse(null);

            if (chunk == null)
            {
                LOG.warn("No chunk with ID {} found in Metashape project {}.  Using the selected chunk instead.",
                    metashapeChunkID, inputFile.getName());
            }
        }
        else if (metashapeChunk != null && !metashapeChunk.isEmpty())
        {
            chunk = document.getChunks().stream()
                .filter(c -> Objects.equals(c.getLabel(), metashapeChunk))
                .findFirst().orElse(null);

            if (chunk == null)
            {
                LOG.warn("No chunk with label \"{}\" found in Metashape project {}.  Using the selected chunk instead.",
                    metashapeChunk, inputFile.getName());
            }
        }

        // Load chunk from document. If no chunk is selected, just use the first chunk in the list.
        if (chunk == null)
        {
            chunk = document.getSelectedChunk();
            if (chunk == null)
            {
                List<MetashapeChunk> chunks = document.getChunks();
                if (chunks.isEmpty())
                {
                    throw new IllegalArgumentException(
                        String.format("No chunks found in Metashape project %s", inputFile.getName()));
                }
                else
                {
                    chunk = chunks.get(0);
                }
            }
        }

        LOG.info("Using Metashape chunk: {} (ID: {})", chunk.getLabel(), chunk.getID());
        return chunk;
    }

    private MetashapeModel resolveMetashapeModel(File inputFile, MetashapeChunk chunk)
    {
        MetashapeModel model = null;

        if (metashapeModelID != null)
        {
            if (metashapeModel != null && !metashapeModel.isEmpty())
            {
                LOG.warn("Both --metashape-model and --metashape-model-id were specified.  The model ID will take precedence.");
            }

            model = chunk.getModels().stream()
                .filter(m -> Objects.equals(m.getID(), metashapeModelID))
                .findFirst().orElse(null);

            if (model == null)
            {
                LOG.warn("No model with ID {} found in chunk \"{}\" (ID {}) of Metashape project {}.  Using the selected model instead.",
                    metashapeModelID, chunk.getLabel(), chunk.getID(), inputFile.getName());
            }
        }
        else if (metashapeModel != null && !metashapeModel.isEmpty())
        {
            model = chunk.getModels().stream()
                .filter(m -> Objects.equals(m.getLabel(), metashapeModel))
                .findFirst().orElse(null);

            if (model == null)
            {
                LOG.warn("No model with label \"{}\" found in chunk \"{}\" (ID {}) of Metashape project {}.  Using the selected model instead.",
                    metashapeModel, chunk.getLabel(), chunk.getID(), inputFile.getName());
            }
        }

        if (model == null)
        {
            // Load model from chunk. If no model is selected, just use the first model in the list.
            model = chunk.getSelectedModel();
            if (model == null)
            {
                List<MetashapeModel> models = chunk.getModels();
                if (models.isEmpty())
                {
                    throw new IllegalArgumentException(
                        String.format("No models found in chunk \"%s\" (ID %d) of Metashape project %s",
                            chunk.getLabel(), chunk.getID(), inputFile.getName()));
                }
                else
                {
                    model = models.get(0);
                }
            }
        }

        LOG.info("Using Metashape model: {} (ID: {})", model.getLabel(), model.getID());

        return model;
    }

    private static void logComplete()
    {
        LOG.info("All command-line processing was successfully completed.");
    }

    private static void handleError(@NotNull Throwable e, @NotNull Runnable next)
    {
        LOG.error("Error occurred while processing command-line arguments.", e);
        next.run();
    }

    private static void logUnrecognizedArg(String fullArg)
    {
        LOG.warn("Argument {} was not recognized and will be ignored.", fullArg);
    }

    private static void logWrongType(String argName, Class<?> expectedType, Object value)
    {
        LOG.warn(
            "Argument {} was expected to be of type {}, but the value \"{}\" could not be converted to that type.  The option will be ignored.",
            argName, expectedType.getSimpleName(), value);
    }

    private static void logMissingValue(String argName)
    {
        LOG.warn("{} used with no value; option will be ignored.", argName);
    }
}
