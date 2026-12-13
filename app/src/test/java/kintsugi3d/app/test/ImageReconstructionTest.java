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

package kintsugi3d.app.test;

import kintsugi3d.builder.core.metrics.ReadonlyColorAppearanceRMSE;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.fit.BasisAndTexturesOptimizationProcess;
import kintsugi3d.builder.fit.ReconstructionShaders;
import kintsugi3d.builder.fit.SpecularFitOptimizable;
import kintsugi3d.builder.fit.SpecularFitResourcesWrapper;
import kintsugi3d.builder.fit.settings.BasisOptimizationSettings;
import kintsugi3d.builder.fit.settings.BasisSettings;
import kintsugi3d.builder.fit.settings.SpecularFitSettings;
import kintsugi3d.builder.io.*;
import kintsugi3d.builder.rendering.ImageReconstruction;
import kintsugi3d.builder.rendering.ReconstructionView;
import kintsugi3d.builder.resources.project.GraphicsResourcesAnalytic;
import kintsugi3d.builder.resources.project.GraphicsResourcesImageSpace;
import kintsugi3d.builder.resources.project.MeshImportException;
import kintsugi3d.builder.resources.project.ReadonlyImageBasedGraphicsResources;
import kintsugi3d.builder.resources.project.texture.ReadonlyTextureResources;
import kintsugi3d.builder.state.settings.DefaultSettings;
import kintsugi3d.builder.state.settings.GeneralSettingsModel;
import kintsugi3d.builder.state.settings.SimpleGeneralSettingsModel;
import kintsugi3d.gl.builders.ProgramBuilder;
import kintsugi3d.gl.core.*;
import kintsugi3d.gl.geometry.VertexGeometry;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.ShaderProgramFactory;
import kintsugi3d.gl.interactive.UserCancellationException;
import kintsugi3d.gl.opengl.OpenGLContext;
import kintsugi3d.gl.opengl.OpenGLContextFactory;
import kintsugi3d.gl.util.ColorArrayImage;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.util.ImageFinder;
import kintsugi3d.util.Potato;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class ImageReconstructionTest
{
    private static final Logger LOG = LoggerFactory.getLogger(ImageReconstructionTest.class);

    private static final File TEST_OUTPUT_DIR = new File("test-output");
    private static final boolean SAVE_TEST_IMAGES = true;
    private static final boolean SAVE_GROUND_TRUTH_SYNTHETIC_IMAGES = false;

    /**
     * Square root of 12
     */
    public static final float SQRT12 = 3.4641016151377544f;

    private ViewSet potatoViewSet;
    private ViewSet potatoViewSetTonemapped;
    private OpenGLContext context;
    private VertexGeometry potatoGeometry;
    private BiConsumer<ReadonlyColorAppearanceRMSE, Float> validationLinear;
    private BiConsumer<ReadonlyColorAppearanceRMSE, Float> validationSRGB;
    private BiConsumer<ReadonlyColorAppearanceRMSE, Float> validationEncoded;
    private Consumer<Program<OpenGLContext>> setupColor;
    private Consumer<Program<OpenGLContext>> setupMetallic;

    private @NotNull ProgressMonitor progressMonitor;

    private static class ProgressMonitorImpl implements ProgressMonitor
    {
        private double maxProgress;
        private int stageCount;
        private int stage;

        @Override
        public void allowUserCancellation()
        {
        }

        @Override
        public void cancelComplete(UserCancellationException e)
        {
        }

        @Override
        public final void start()
        {
            stage = 0;
        }

        @Override
        public void setProcessName(String processName)
        {
        }

        @Override
        public final void setStageCount(int count)
        {
            stageCount = count;
        }

        @Override
        public final void setStage(int stage, String message)
        {
            this.stage = stage;
            LOG.info("[{}/{}] {}", stage, stageCount, message);
        }

        @Override
        public final void advanceStage(String message)
        {
            setStage(stage + 1, message);
        }

        @Override
        public final void setMaxProgress(double maxProgress)
        {
            this.maxProgress = maxProgress;
        }

        @Override
        public final void setProgress(double progress, String message)
        {
            LOG.info("[{}%] {}", progress / maxProgress * 100, message);
        }

        @Override
        public final void complete()
        {
            LOG.info("COMPLETE!");
        }

        @Override
        public final void fail(Throwable e)
        {
            LOG.error("FAILED!", e);
        }

        @Override
        public final void blocked()
        {
            LOG.error("BLOCKED!");
        }
    }

    @BeforeEach
    final void setUp() throws IOException
    {
        progressMonitor = new ProgressMonitorImpl();
        ViewSetDirectories directories = new ViewSetDirectories();
        directories.setFullResImagesNeedUndistort(true);
        potatoViewSet = ViewSetReaderFromVSET.getInstance()
            .readFromStream(
                Objects.requireNonNull(getClass().getClassLoader().getResourceAsStream("Structured34View.vset"),
                    "Could not find testing view set"),
                directories)
            .finish();
        potatoViewSet.getProjectSettings().set("occlusionEnabled", false);

        potatoViewSetTonemapped = potatoViewSet.copy();

        // Using tonemapping from the Guan Yu dataset
        potatoViewSetTonemapped.setLuminanceEncoding(new double [] { 0.031, 0.090, 0.198, 0.362, 0.591, 0.900 },
            new byte [] { 50, 105, (byte)140, (byte)167, (byte)176, (byte)185 });

        context = OpenGLContextFactory.getInstance().buildWindow("Kintsugi 3D Builder Tests", 1, 1).create().getContext();
        context.getState().enableDepthTest();

        Potato potato = new Potato(50, 0.75f, 0.1f, 250000, new SplittableRandom("Potato".hashCode()));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        potato.writeToStream(new PrintStream(out, false, StandardCharsets.UTF_8));

        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        potatoGeometry = VertexGeometry.createFromOBJStream(in);

        validationLinear = (rmse, noiseScale) -> assertEquals(noiseScaleToRMSE(noiseScale), rmse.getNormalizedLinear(), 0.001);
        validationSRGB = (rmse, noiseScale) -> assertEquals(noiseScaleToRMSE(noiseScale), rmse.getNormalizedSRGB(), 0.001);

        // TODO figure out why we need a higher validation delta for this one?
        validationEncoded = (rmse, noiseScale) -> assertEquals(noiseScaleToRMSE(noiseScale), rmse.getEncodedGroundTruth(), 0.005);

        setupColor = program -> program.setUniform("diffuseColor", new Vector3(1.0f, 0.8f, 0.2f));
        setupMetallic = program ->
        {
            program.setUniform("diffuseColor", new Vector3(0.0f, 0.0f, 0.0f));
            program.setUniform("specularColor", new Vector3(1.0f, 0.8f, 0.2f));
        };

        if (SAVE_GROUND_TRUTH_SYNTHETIC_IMAGES)
        {
            saveGroundTruthSyntheticImages(potatoViewSet, factory -> createGroundTruthProgram(factory, p->{}),
                "groundTruthSynthetic_grayscale");
            saveGroundTruthSyntheticImages(potatoViewSet, factory -> createGroundTruthProgram(factory, setupColor),
                "groundTruthSynthetic_color");
            saveGroundTruthSyntheticImages(potatoViewSet, factory -> createGroundTruthProgram(factory, setupMetallic),
                "groundTruthSynthetic_metallic");
            saveGroundTruthSyntheticImages(potatoViewSetTonemapped, factory -> createGroundTruthProgram(factory, p->{}),
                "groundTruthSynthetic_grayscaleTonemapped");
            saveGroundTruthSyntheticImages(potatoViewSetTonemapped, factory -> createGroundTruthProgram(factory, setupColor),
                "groundTruthSynthetic_colorTonemapped");
            saveGroundTruthSyntheticImages(potatoViewSetTonemapped, factory -> createGroundTruthProgram(factory, setupMetallic),
                "groundTruthSynthetic_metallicTonemapped");
        }
    }

    private void saveGroundTruthSyntheticImages(
        @NotNull ViewSet viewSet,
        @NotNull Function<ShaderProgramFactory<OpenGLContext>, ProgramObject<OpenGLContext>> groundTruthProgramCreator,
        @NotNull String groundTruthName)
        throws IOException
    {
        GeneralSettingsModel globalSettings = new SimpleGeneralSettingsModel();
        DefaultSettings.applyGlobalDefaults(globalSettings);

        BasisSettings basisSettings = new BasisOptimizationSettings();
        basisSettings.setMaterialCount(1);

        SpecularFitResourcesWrapper<OpenGLContext> programFactory = new SpecularFitResourcesWrapper<>(true, basisSettings);

        try (GraphicsResourcesAnalytic<OpenGLContext> resources = new GraphicsResourcesAnalytic<>(context, viewSet, potatoGeometry);
            ProgramObject<OpenGLContext> groundTruthProgram = groundTruthProgramCreator.apply(programFactory.wrap(resources));
            DrawableResource<OpenGLContext> groundTruthDrawable = resources.createDrawable(groundTruthProgram))
        {
            groundTruthProgram.setUniform("noiseScale", 0.0f);
            resources.setupShaderProgram(groundTruthProgram);

            try (FramebufferObject<OpenGLContext> groundTruthFBO = context.buildFramebufferObject(256, 256)
                .addColorAttachment(ColorFormat.RGBA32F)
                .addDepthAttachment()
                .createFramebufferObject())
            {
                File outputDirectory = new File(TEST_OUTPUT_DIR, groundTruthName);
                outputDirectory.mkdirs();

                for (View view : viewSet.getViews())
                {
                    renderGroundTruth(view, groundTruthDrawable, groundTruthFBO);
                    groundTruthFBO.getTextureReaderForColorAttachment(0).saveToFile("PNG",
                        new File(outputDirectory, MessageFormat.format("{0,number,0000}.png", view.getGPUViewIndex())));
                }
            }
        }
    }

    @AfterEach
    final void tearDown()
    {
        context.close();
    }

    private static float noiseScaleToRMSE(float noiseScale)
    {
        return noiseScale / SQRT12;
    }

    private static @NotNull Function<ShaderProgramFactory<OpenGLContext>, ProgramObject<OpenGLContext>>
        getProgramCreator(String testShaderName, @NotNull Consumer<Program<OpenGLContext>> setupShader)
    {
        return
            programFactory ->
            {
                try
                {
                    ProgramObject<OpenGLContext> program = programFactory.createProgram(
                            new File("shaders/common/imgspace.vert"),
                            new File("shaders/test/" + testShaderName + ".frag"));
                    setupShader.accept(program);
                    return program;
                }
                catch (IOException e)
                {
                    throw new UncheckedIOException(e);
                }
            };
    }

    @Test
    @DisplayName("Normalized linear reconstruction error, grayscale synthetic data")
    final void normalizedLinear_grayscale() throws IOException
    {
        // TODO switch from gamma to sRGB decoding for the cases without ColorChecker values
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithLinearNoise", p->{}),
            factory -> createGroundTruthProgram(factory, p->{}), validationLinear, "normalizedLinear_grayscale");
    }

    @Test
    @DisplayName("Normalized linear reconstruction error, grayscale tonemapped synthetic data")
    final void normalizedLinear_grayscaleTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithLinearNoise", p->{}),
            factory -> createGroundTruthProgram(factory, p->{}), validationLinear, "normalizedLinear_grayscaleTonemapped");
    }

    @Test
    @DisplayName("Normalized linear reconstruction error, color synthetic data")
    final void normalizedLinear_color() throws IOException
    {
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithLinearColorNoise", setupColor),
            factory -> createGroundTruthProgram(factory, setupColor), validationLinear, "normalizedLinear_color");
    }

    @Test
    @DisplayName("Normalized linear reconstruction error, color tonemapped synthetic data")
    final void normalizedLinear_colorTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithLinearColorNoise", setupColor),
            factory -> createGroundTruthProgram(factory, setupColor), validationLinear, "normalizedLinear_colorTonemapped");
    }

    @Test
    @DisplayName("Normalized linear reconstruction error, metallic synthetic data")
    final void normalizedLinear_metallic() throws IOException
    {
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithLinearColorNoise", setupMetallic),
            factory -> createGroundTruthProgram(factory, setupMetallic), validationLinear, "normalizedLinear_metallic");
    }

    @Test
    @DisplayName("Normalized linear reconstruction error, metallic tonemapped synthetic data")
    final void normalizedLinear_metallicTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithLinearColorNoise", setupMetallic),
            factory -> createGroundTruthProgram(factory, setupMetallic), validationLinear, "normalizedLinear_metallicTonemapped");
    }

    @Test
    @DisplayName("Normalized sRGB reconstruction error, grayscale synthetic data")
    final void normalizedSRGB_grayscale() throws IOException
    {
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithSRGBNoise", p->{}),
            factory -> createGroundTruthProgram(factory, p->{}), validationSRGB, "normalizedSRGB_grayscale");
    }

    @Test
    @DisplayName("Normalized sRGB reconstruction error, grayscale tonemapped synthetic data")
    final void normalizedSRGB_grayscaleTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithSRGBNoise", p->{}),
            factory -> createGroundTruthProgram(factory, p->{}), validationSRGB, "normalizedSRGB_grayscaleTonemapped");
    }

    @Test
    @DisplayName("Normalized sRGB reconstruction error, color synthetic data")
    final void normalizedSRGB_color() throws IOException
    {
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithSRGBColorNoise", setupColor),
            factory -> createGroundTruthProgram(factory, setupColor), validationSRGB, "normalizedSRGB_color");
    }

    @Test
    @DisplayName("Normalized sRGB reconstruction error, color tonemapped synthetic data")
    final void normalizedSRGB_colorTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithSRGBColorNoise", setupColor),
            factory -> createGroundTruthProgram(factory, setupColor), validationSRGB, "normalizedSRGB_colorTonemapped");
    }

    @Test
    @DisplayName("Normalized sRGB reconstruction error, metallic synthetic data")
    final void normalizedSRGB_metallic() throws IOException
    {
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithSRGBColorNoise", setupMetallic),
            factory -> createGroundTruthProgram(factory, setupMetallic), validationSRGB, "normalizedSRGB_metallic");
    }

    @Test
    @DisplayName("Normalized sRGB reconstruction error, metallic tonemapped synthetic data")
    final void normalizedSRGB_metallicTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithSRGBColorNoise", setupMetallic),
            factory -> createGroundTruthProgram(factory, setupMetallic), validationSRGB, "normalizedSRGB_metallicTonemapped");
    }

    @Test
    @DisplayName("Tonemapped and lit reconstruction error, grayscale synthetic data")
    final void tonemappedLit_grayscale() throws IOException
    {
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithTonemappedLitNoise", p->{}),
            factory -> createGroundTruthProgram(factory, p->{}), validationEncoded, "tonemappedLit_grayscale");
    }

    @Test
    @DisplayName("Tonemapped and lit reconstruction error, grayscale tonemapped synthetic data")
    final void tonemappedLit_grayscaleTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithTonemappedLitNoise", p->{}),
            factory -> createGroundTruthProgram(factory, p->{}), validationEncoded, "tonemappedLit_grayscaleTonemapped");
    }

    @Test
    @DisplayName("Tonemapped and lit reconstruction error, color synthetic data")
    final void tonemappedLit_color() throws IOException
    {
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithTonemappedLitColorNoise", setupColor),
            factory -> createGroundTruthProgram(factory, setupColor), validationEncoded, "tonemappedLit_color");
    }

    @Test
    @DisplayName("Tonemapped and lit reconstruction error, color tonemapped synthetic data")
    final void tonemappedLit_colorTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithTonemappedLitColorNoise", setupColor),
            factory -> createGroundTruthProgram(factory, setupColor), validationEncoded, "tonemappedLit_colorTonemapped");
    }

    @Test
    @DisplayName("Tonemapped and lit reconstruction error, metallic synthetic data")
    final void tonemappedLit_metallic() throws IOException
    {
        verifyMultiple(potatoViewSet, getProgramCreator("syntheticWithTonemappedLitColorNoise", setupMetallic),
            factory -> createGroundTruthProgram(factory, setupMetallic), validationEncoded, "tonemappedLit_metallic");
    }

    @Test
    @DisplayName("Tonemapped and lit reconstruction error, metallic tonemapped synthetic data")
    final void tonemappedLit_metallicTonemapped() throws IOException
    {
        verifyMultiple(potatoViewSetTonemapped, getProgramCreator("syntheticWithTonemappedLitColorNoise", setupMetallic),
            factory -> createGroundTruthProgram(factory, setupMetallic), validationEncoded, "tonemappedLit_metallicTonemapped");
    }

//    @Test
//    @DisplayName("Grayscale smooth synthetic data fit")
//    void testFit_grayscaleSmooth()
//    {
//        testFitSynthetic(potatoViewSet,
//            builder -> builder
//                .define("NORMAL_MAP_SCALE", 0.0)
//                .define("DEFAULT_DIFFUSE_COLOR", "vec3(0.5, 0.5, 0.5)")
//                .define("DEFAULT_SPECULAR_COLOR", "vec3(0.04, 0.04, 0.04)")
//                .define("DEFAULT_SPECULAR_ROUGHNESS", "vec3(0.25, 0.25, 0.25)"),
//            fit ->
//            {
//                ColorList specularReflectivityList = fit.getSpecularReflectivityMap().getColorTextureReader().readColorListRGBA();
//                ColorList roughnessList = fit.getSpecularRoughnessMap().getColorTextureReader().readColorListRGBA();
//                ColorList diffuseList = fit.getDiffuseMap().getColorTextureReader().readColorListRGBA();
//                ColorList normalList = fit.getNormalMap().getColorTextureReader().readColorListRGBA();
//
//            .define("TEXTURE_DIFFUSE", textureResources.getDiffuseMap() != null)
//            .define("TEXTURE_NORMAL", textureResources.getNormalMap() != null)
//            .define("TEXTURE_SPECULAR", textureResources.getSpecularReflectivityMap() != null)
//            .define("TEXTURE_ROUGHNESS", textureResources.getSpecularRoughnessMap() != null)
//            .define("TEXTURE_OCCLUSION", textureResources.getOcclusionMap() != null)
//            .define("TEXTURE_ALBEDO", textureResources.getAlbedoMap() != null)
//            .define("TEXTURE_ORM", textureResources.getORMMap() != null)
//                float expectedReflectivity = (float)SRGB.fromLinear(0.04);
//                float expectedRoughness = 0.25f;
//                float expectedDiffuseTone = (float)SRGB.fromLinear(0.5);
//
//                for (Vector4 reflectivity : specularReflectivityList)
//                {
//                    assertEquals(expectedReflectivity, reflectivity.x, 0.001f);
//                    assertEquals(expectedReflectivity, reflectivity.y, 0.001f);
//                    assertEquals(expectedReflectivity, reflectivity.z, 0.001f);
//                    assertEquals(1.0f, reflectivity.w);
//                }
//
//                for (Vector4 roughness : roughnessList)
//                {
//                    assertEquals(expectedRoughness, roughness.x, 0.001f);
//                    assertEquals(expectedRoughness, roughness.y, 0.001f);
//                    assertEquals(expectedRoughness, roughness.z, 0.001f);
//                    assertEquals(1.0f, roughness.w);
//                }
//
//                for (Vector4 diffuseColor : diffuseList)
//                {
//                    assertEquals(expectedDiffuseTone, diffuseColor.x, 0.001f);
//                    assertEquals(expectedDiffuseTone, diffuseColor.y, 0.001f);
//                    assertEquals(expectedDiffuseTone, diffuseColor.z, 0.001f);
//                    assertEquals(1.0f, diffuseColor.w);
//                }
//
//                for (Vector4 packedNormal : normalList)
//                {
//                    assertEquals(0.5f, packedNormal.x, 0.001f);
//                    assertEquals(0.5f, packedNormal.y, 0.001f);
//                    assertEquals(1.0f, packedNormal.z, 0.001f);
//                    assertEquals(1.0f, packedNormal.w);
//                }
//            },
//            rmse ->
//            {
//                System.out.println("Encoded RMSE: " + rmse.getEncodedGroundTruth());
//                System.out.println("Normalized sRGB RMSE: " + rmse.getNormalizedSRGB());
//                System.out.println("Normalized linear RMSE: " + rmse.getNormalizedLinear());
//                assertTrue (rmse.getEncodedGroundTruth() < 0.1);
//                assertTrue (rmse.getNormalizedSRGB() < 0.1);
//                assertTrue (rmse.getNormalizedLinear() < 0.1);
//            },
//            "testFit_grayscaleSmooth");
//    }
//
//    @Test
//    @DisplayName("Color smooth synthetic data fit")
//    void testFit_colorSmooth()
//    {
//        testFitSynthetic(potatoViewSet,
//            builder -> builder
//                .define("DEFAULT_DIFFUSE_COLOR", "vec3(1.0, 0.8, 0.2)")
//                .define("DEFAULT_SPECULAR_COLOR", "vec3(0.04, 0.04, 0.04)")
//                .define("DEFAULT_SPECULAR_ROUGHNESS", "vec3(0.25, 0.25, 0.25)")
//                .define("NORMAL_MAP_SCALE", 0.0),
//            fit ->
//            {
//                ColorList specularReflectivityList = fit.getSpecularReflectivityMap().getColorTextureReader().readColorListRGBA();
//                ColorList roughnessList = fit.getSpecularRoughnessMap().getColorTextureReader().readColorListRGBA();
//                ColorList diffuseList = fit.getDiffuseMap().getColorTextureReader().readColorListRGBA();
//                ColorList normalList = fit.getNormalMap().getColorTextureReader().readColorListRGBA();
//
//                float expectedReflectivity = (float)SRGB.fromLinear(0.04);
//                float expectedRoughness = 0.25f;
//                Vector3 expectedDiffuseColor = SRGB.fromLinear(new Vector3(1.0f, 0.8f, 0.2f));
//
//                for (Vector4 reflectivity : specularReflectivityList)
//                {
//                    assertEquals(expectedReflectivity, reflectivity.x, 0.001f);
//                    assertEquals(expectedReflectivity, reflectivity.y, 0.001f);
//                    assertEquals(expectedReflectivity, reflectivity.z, 0.001f);
//                    assertEquals(1.0f, reflectivity.w);
//                }
//
//                for (Vector4 roughness : roughnessList)
//                {
//                    assertEquals(expectedRoughness, roughness.x, 0.001f);
//                    assertEquals(expectedRoughness, roughness.y, 0.001f);
//                    assertEquals(expectedRoughness, roughness.z, 0.001f);
//                    assertEquals(1.0f, roughness.w);
//                }
//
//                for (Vector4 diffuseColor : diffuseList)
//                {
//                    assertEquals(expectedDiffuseColor.x, diffuseColor.x, 0.001f);
//                    assertEquals(expectedDiffuseColor.y, diffuseColor.y, 0.001f);
//                    assertEquals(expectedDiffuseColor.z, diffuseColor.z, 0.001f);
//                    assertEquals(1.0f, diffuseColor.w);
//                }
//
//                for (Vector4 packedNormal : normalList)
//                {
//                    assertEquals(0.5f, packedNormal.x, 0.001f);
//                    assertEquals(0.5f, packedNormal.y, 0.001f);
//                    assertEquals(1.0f, packedNormal.z, 0.001f);
//                    assertEquals(1.0f, packedNormal.w);
//                }
//            },
//            rmse ->
//            {
//                System.out.println("Encoded RMSE: " + rmse.getEncodedGroundTruth());
//                System.out.println("Normalized sRGB RMSE: " + rmse.getNormalizedSRGB());
//                System.out.println("Normalized linear RMSE: " + rmse.getNormalizedLinear());
//                assertTrue (rmse.getEncodedGroundTruth() < 0.1);
//                assertTrue (rmse.getNormalizedSRGB() < 0.1);
//                assertTrue (rmse.getNormalizedLinear() < 0.1);
//            },
//            "testFit_colorSmooth");
//    }
//
//    @Test
//    @DisplayName("Metallic smooth synthetic data fit")
//    void testFit_metallicSmooth()
//    {
//        testFitSynthetic(potatoViewSet,
//            builder -> builder
//                .define("DEFAULT_DIFFUSE_COLOR", "vec3(0.0, 0.0, 0.0)")
//                .define("DEFAULT_SPECULAR_COLOR", "vec3(1.0, 0.8, 0.2)")
//                .define("DEFAULT_SPECULAR_ROUGHNESS", "vec3(0.25, 0.25, 0.25)")
//                .define("NORMAL_MAP_SCALE", 0.0),
//            fit ->
//            {
//                ColorList specularReflectivityList = fit.getSpecularReflectivityMap().getColorTextureReader().readColorListRGBA();
//                ColorList roughnessList = fit.getSpecularRoughnessMap().getColorTextureReader().readColorListRGBA();
//                ColorList diffuseList = fit.getDiffuseMap().getColorTextureReader().readColorListRGBA();
//                ColorList normalList = fit.getNormalMap().getColorTextureReader().readColorListRGBA();
//
//                Vector3 expectedReflectivity = SRGB.fromLinear(new Vector3(1.0f, 0.8f, 0.2f));
//                float expectedDiffuse = 0.0f;
//                float expectedRoughness = 0.25f;
//
//                for (Vector4 reflectivity : specularReflectivityList)
//                {
//                    assertEquals(expectedReflectivity.x, reflectivity.x, 0.001f);
//                    assertEquals(expectedReflectivity.y, reflectivity.y, 0.001f);
//                    assertEquals(expectedReflectivity.z, reflectivity.z, 0.001f);
//                    assertEquals(1.0f, reflectivity.w);
//                }
//
//                for (Vector4 roughness : roughnessList)
//                {
//                    assertEquals(expectedRoughness, roughness.x, 0.001f);
//                    assertEquals(expectedRoughness, roughness.y, 0.001f);
//                    assertEquals(expectedRoughness, roughness.z, 0.001f);
//                    assertEquals(1.0f, roughness.w);
//                }
//
//                for (Vector4 diffuseColor : diffuseList)
//                {
//                    assertEquals(expectedDiffuse, diffuseColor.x, 0.001f);
//                    assertEquals(expectedDiffuse, diffuseColor.y, 0.001f);
//                    assertEquals(expectedDiffuse, diffuseColor.z, 0.001f);
//                    assertEquals(1.0f, diffuseColor.w);
//                }
//
//                for (Vector4 packedNormal : normalList)
//                {
//                    assertEquals(0.5f, packedNormal.x, 0.001f);
//                    assertEquals(0.5f, packedNormal.y, 0.001f);
//                    assertEquals(1.0f, packedNormal.z, 0.001f);
//                    assertEquals(1.0f, packedNormal.w);
//                }
//            },
//            rmse ->
//            {
//                System.out.println("Encoded RMSE: " + rmse.getEncodedGroundTruth());
//                System.out.println("Normalized sRGB RMSE: " + rmse.getNormalizedSRGB());
//                System.out.println("Normalized linear RMSE: " + rmse.getNormalizedLinear());
//                assertTrue (rmse.getEncodedGroundTruth() < 0.1);
//                assertTrue (rmse.getNormalizedSRGB() < 0.1);
//                assertTrue (rmse.getNormalizedLinear() < 0.1);
//            },
//            "testFit_metallicSmooth");
//    }
//
//    @Test
//    @DisplayName("Grayscale bumpy synthetic data fit")
//    void testFit_grayscaleBumpy()
//    {
//        testFitSynthetic(potatoViewSet,
//            builder -> builder
//                .define("NORMAL_MAP_SCALE", 1.0)
//                .define("DEFAULT_DIFFUSE_COLOR", "vec3(0.5, 0.5, 0.5)")
//                .define("DEFAULT_SPECULAR_COLOR", "vec3(0.04, 0.04, 0.04)")
//                .define("DEFAULT_SPECULAR_ROUGHNESS", "vec3(0.25, 0.25, 0.25)"),
//            fit ->
//            {
//                ColorList specularReflectivityList = fit.getSpecularReflectivityMap().getColorTextureReader().readColorListRGBA();
//                ColorList roughnessList = fit.getSpecularRoughnessMap().getColorTextureReader().readColorListRGBA();
//                ColorList diffuseList = fit.getDiffuseMap().getColorTextureReader().readColorListRGBA();
//                ColorList normalList = fit.getNormalMap().getColorTextureReader().readColorListRGBA();
//
//                float expectedReflectivity = (float)SRGB.fromLinear(0.04);
//                float expectedRoughness = 0.25f;
//                float expectedDiffuseTone = (float)SRGB.fromLinear(0.5);
//
//                for (Vector4 reflectivity : specularReflectivityList)
//                {
//                    assertEquals(expectedReflectivity, reflectivity.x, 0.001f);
//                    assertEquals(expectedReflectivity, reflectivity.y, 0.001f);
//                    assertEquals(expectedReflectivity, reflectivity.z, 0.001f);
//                    assertEquals(1.0f, reflectivity.w);
//                }
//
//                for (Vector4 roughness : roughnessList)
//                {
//                    assertEquals(expectedRoughness, roughness.x, 0.001f);
//                    assertEquals(expectedRoughness, roughness.y, 0.001f);
//                    assertEquals(expectedRoughness, roughness.z, 0.001f);
//                    assertEquals(1.0f, roughness.w);
//                }
//
//                for (Vector4 diffuseColor : diffuseList)
//                {
//                    assertEquals(expectedDiffuseTone, diffuseColor.x, 0.001f);
//                    assertEquals(expectedDiffuseTone, diffuseColor.y, 0.001f);
//                    assertEquals(expectedDiffuseTone, diffuseColor.z, 0.001f);
//                    assertEquals(1.0f, diffuseColor.w);
//                }
//            },
//            rmse ->
//            {
//                System.out.println("Encoded RMSE: " + rmse.getEncodedGroundTruth());
//                System.out.println("Normalized sRGB RMSE: " + rmse.getNormalizedSRGB());
//                System.out.println("Normalized linear RMSE: " + rmse.getNormalizedLinear());
//                assertTrue (rmse.getEncodedGroundTruth() < 0.1);
//                assertTrue (rmse.getNormalizedSRGB() < 0.1);
//                assertTrue (rmse.getNormalizedLinear() < 0.1);
//            },
//            "testFit_grayscaleBumpy");
//    }
//
//    @Test
//    @DisplayName("Color bumpy synthetic data fit")
//    void testFit_colorBumpy()
//    {
//        testFitSynthetic(potatoViewSet,
//            builder -> builder
//                .define("DEFAULT_DIFFUSE_COLOR", "vec3(1.0, 0.8, 0.2)")
//                .define("DEFAULT_SPECULAR_COLOR", "vec3(0.04, 0.04, 0.04)")
//                .define("DEFAULT_SPECULAR_ROUGHNESS", "vec3(0.25, 0.25, 0.25)")
//                .define("NORMAL_MAP_SCALE", 1.0),
//            fit ->
//            {
//                ColorList specularReflectivityList = fit.getSpecularReflectivityMap().getColorTextureReader().readColorListRGBA();
//                ColorList roughnessList = fit.getSpecularRoughnessMap().getColorTextureReader().readColorListRGBA();
//                ColorList diffuseList = fit.getDiffuseMap().getColorTextureReader().readColorListRGBA();
//                ColorList normalList = fit.getNormalMap().getColorTextureReader().readColorListRGBA();
//
//                float expectedReflectivity = (float)SRGB.fromLinear(0.04);
//                float expectedRoughness = 0.25f;
//                Vector3 expectedDiffuseColor = SRGB.fromLinear(new Vector3(1.0f, 0.8f, 0.2f));
//
//                for (Vector4 reflectivity : specularReflectivityList)
//                {
//                    assertEquals(expectedReflectivity, reflectivity.x, 0.001f);
//                    assertEquals(expectedReflectivity, reflectivity.y, 0.001f);
//                    assertEquals(expectedReflectivity, reflectivity.z, 0.001f);
//                    assertEquals(1.0f, reflectivity.w);
//                }
//
//                for (Vector4 roughness : roughnessList)
//                {
//                    assertEquals(expectedRoughness, roughness.x, 0.001f);
//                    assertEquals(expectedRoughness, roughness.y, 0.001f);
//                    assertEquals(expectedRoughness, roughness.z, 0.001f);
//                    assertEquals(1.0f, roughness.w);
//                }
//
//                for (Vector4 diffuseColor : diffuseList)
//                {
//                    assertEquals(expectedDiffuseColor.x, diffuseColor.x, 0.001f);
//                    assertEquals(expectedDiffuseColor.y, diffuseColor.y, 0.001f);
//                    assertEquals(expectedDiffuseColor.z, diffuseColor.z, 0.001f);
//                    assertEquals(1.0f, diffuseColor.w);
//                }
//            },
//            rmse ->
//            {
//                System.out.println("Encoded RMSE: " + rmse.getEncodedGroundTruth());
//                System.out.println("Normalized sRGB RMSE: " + rmse.getNormalizedSRGB());
//                System.out.println("Normalized linear RMSE: " + rmse.getNormalizedLinear());
//                assertTrue (rmse.getEncodedGroundTruth() < 0.1);
//                assertTrue (rmse.getNormalizedSRGB() < 0.1);
//                assertTrue (rmse.getNormalizedLinear() < 0.1);
//            },
//            "testFit_colorBumpy");
//    }
//
//    @Test
//    @DisplayName("Metallic bumpy synthetic data fit")
//    void testFit_metallicBumpy()
//    {
//        testFitSynthetic(potatoViewSet,
//            builder -> builder
//                .define("DEFAULT_DIFFUSE_COLOR", "vec3(0.0, 0.0, 0.0)")
//                .define("DEFAULT_SPECULAR_COLOR", "vec3(1.0, 0.8, 0.2)")
//                .define("DEFAULT_SPECULAR_ROUGHNESS", "vec3(0.25, 0.25, 0.25)")
//                .define("NORMAL_MAP_SCALE", 1.0),
//            fit ->
//            {
//                ColorList specularReflectivityList = fit.getSpecularReflectivityMap().getColorTextureReader().readColorListRGBA();
//                ColorList roughnessList = fit.getSpecularRoughnessMap().getColorTextureReader().readColorListRGBA();
//                ColorList diffuseList = fit.getDiffuseMap().getColorTextureReader().readColorListRGBA();
//                ColorList normalList = fit.getNormalMap().getColorTextureReader().readColorListRGBA();
//
//                Vector3 expectedReflectivity = SRGB.fromLinear(new Vector3(1.0f, 0.8f, 0.2f));
//                float expectedDiffuse = 0.0f;
//                float expectedRoughness = 0.25f;
//
//                for (Vector4 reflectivity : specularReflectivityList)
//                {
//                    assertEquals(expectedReflectivity.x, reflectivity.x, 0.001f);
//                    assertEquals(expectedReflectivity.y, reflectivity.y, 0.001f);
//                    assertEquals(expectedReflectivity.z, reflectivity.z, 0.001f);
//                    assertEquals(1.0f, reflectivity.w);
//                }
//
//                for (Vector4 roughness : roughnessList)
//                {
//                    assertEquals(expectedRoughness, roughness.x, 0.001f);
//                    assertEquals(expectedRoughness, roughness.y, 0.001f);
//                    assertEquals(expectedRoughness, roughness.z, 0.001f);
//                    assertEquals(1.0f, roughness.w);
//                }
//
//                for (Vector4 diffuseColor : diffuseList)
//                {
//                    assertEquals(expectedDiffuse, diffuseColor.x, 0.001f);
//                    assertEquals(expectedDiffuse, diffuseColor.y, 0.001f);
//                    assertEquals(expectedDiffuse, diffuseColor.z, 0.001f);
//                    assertEquals(1.0f, diffuseColor.w);
//                }
//            },
//            rmse ->
//            {
//                System.out.println("Encoded RMSE: " + rmse.getEncodedGroundTruth());
//                System.out.println("Normalized sRGB RMSE: " + rmse.getNormalizedSRGB());
//                System.out.println("Normalized linear RMSE: " + rmse.getNormalizedLinear());
//                assertTrue (rmse.getEncodedGroundTruth() < 0.1);
//                assertTrue (rmse.getNormalizedSRGB() < 0.1);
//                assertTrue (rmse.getNormalizedLinear() < 0.1);
//            },
//            "testFit_metallicBumpy");
//    }

    @Test
    @DisplayName("Rodin fit, from Metashape export")
    final void testFit_rodinMetashape() throws Exception
    {
        testFitMetashape(
            "Rodin/Mia_001239_Rodin_399cameras.xml",
            "Rodin/Mia_001239_Rodin_200kAverage.obj",
            "Rodin/Processed dark 25",
            rmse ->
            {
                LOG.info("Encoded RMSE: {}", rmse.getEncodedGroundTruth());
                LOG.info("Normalized sRGB RMSE: {}", rmse.getNormalizedSRGB());
                LOG.info("Normalized linear RMSE: {}", rmse.getNormalizedLinear());
                assertTrue (rmse.getEncodedGroundTruth() < 0.1);
                assertTrue (rmse.getNormalizedSRGB() < 0.1);
                assertTrue (rmse.getNormalizedLinear() < 0.1);
            },
            "Rodin_metashape");
    }

    private static ProgramObject<OpenGLContext> createGroundTruthProgram(
        @NotNull ShaderProgramFactory<OpenGLContext> programFactory, @NotNull Consumer<Program<OpenGLContext>> setupShader)
    {
        try
        {
            ProgramObject<OpenGLContext> program = programFactory.createProgram(
                    new File("shaders/common/imgspace.vert"),
                    new File("shaders/test/syntheticTonemapped.frag"));
            setupShader.accept(program);
            return program;
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private void verifyMultiple(
        @NotNull ViewSet viewSet,
        @NotNull Function<ShaderProgramFactory<OpenGLContext>, ProgramObject<OpenGLContext>> testProgramCreator,
        @NotNull Function<ShaderProgramFactory<OpenGLContext>, ProgramObject<OpenGLContext>> groundTruthProgramCreator,
        @NotNull BiConsumer<ReadonlyColorAppearanceRMSE, Float> validationByNoiseScale,
        String testName)  throws IOException
    {
        float[] noiseScaleTests = { 0.0f, 0.1f, 0.25f, 0.5f, 1.0f };

        for (float noiseScale : noiseScaleTests)
        {
            testSynthetic(
                viewSet,
                programFactory ->
                {
                    ProgramObject<OpenGLContext> program = testProgramCreator.apply(programFactory);
                    program.setUniform("noiseScale", noiseScale);
                    return program;
                },
                groundTruthProgramCreator,
                rmse -> validationByNoiseScale.accept(rmse, noiseScale),
                MessageFormat.format("{0} ({1,number,0.00})", testName, noiseScale));
        }
    }

    private void testSynthetic(
        @NotNull ViewSet viewSet,
        @NotNull Function<ShaderProgramFactory<OpenGLContext>, ProgramObject<OpenGLContext>> testProgramCreator,
        @NotNull Function<ShaderProgramFactory<OpenGLContext>, ProgramObject<OpenGLContext>> groundTruthProgramCreator,
        @NotNull Consumer<ReadonlyColorAppearanceRMSE> validation,
        @NotNull String testName) throws IOException
    {
        GeneralSettingsModel globalSettings = new SimpleGeneralSettingsModel();
        DefaultSettings.applyGlobalDefaults(globalSettings);

        BasisSettings basisSettings = new BasisOptimizationSettings();
        basisSettings.setMaterialCount(1);


        try (GraphicsResourcesAnalytic<OpenGLContext> resources = new GraphicsResourcesAnalytic<>(context, viewSet, potatoGeometry))
        {
            ShaderProgramFactory<OpenGLContext> programFactory =
                new SpecularFitResourcesWrapper<OpenGLContext>(true, basisSettings).wrap(resources);
            try (
                ProgramObject<OpenGLContext> groundTruthProgram = groundTruthProgramCreator.apply(programFactory);
                DrawableResource<OpenGLContext> groundTruthDrawable = resources.createDrawable(groundTruthProgram))
            {
                groundTruthProgram.setUniform("noiseScale", 0.0f);
                resources.setupShaderProgram(groundTruthProgram);

                try (FramebufferObject<OpenGLContext> groundTruthFBO = context.buildFramebufferObject(256, 256)
                    .addColorAttachment(ColorFormat.RGBA32F)
                    .addDepthAttachment()
                    .createFramebufferObject();
                     ImageReconstruction<OpenGLContext> reconstruction = new ImageReconstruction<>(
                         viewSet,
                         builder -> builder
                             .addColorAttachment(ColorFormat.RGBA32F)
                             .addDepthAttachment(),
                         builder -> builder
                             .addColorAttachment(ColorFormat.RGBA32F)
                             .addDepthAttachment(),
                         ReconstructionShaders.getIncidentRadianceProgramBuilder(programFactory),
                         resources,
                         view -> renderGroundTruth(view, groundTruthDrawable, groundTruthFBO));
                     ProgramObject<OpenGLContext> syntheticWithNoise = testProgramCreator.apply(programFactory);
                     DrawableResource<OpenGLContext> drawable = resources.createDrawable(syntheticWithNoise))
                {
                    resources.setupShaderProgram(syntheticWithNoise);

                    File outputDirectory = new File(TEST_OUTPUT_DIR, testName);
                    outputDirectory.mkdirs();

                    for (ReconstructionView<OpenGLContext> view : reconstruction)
                    {
                        // Pass light intensity for noise generation methods that depend on it.
                        syntheticWithNoise.setUniform("reconstructionLightIntensity", view.getView().getLightIntensity());

                        ReadonlyColorAppearanceRMSE rmse = view.reconstruct(drawable);

                        if (SAVE_TEST_IMAGES)
                        {
                            view.getReconstructionFramebuffer().getTextureReaderForColorAttachment(0)
                                .saveToFile("PNG", new File(outputDirectory,
                                        MessageFormat.format("{0,number,0000}.png", view.getView().getGPUViewIndex())),
                                    // Luminance encoding expects [0, 1] range, but encodes in [0, 255] range.
                                    // Tonemapper parameter taken by saveToFile assumes both are [0, 255]
                                    (color, index) -> viewSet.getLuminanceEncoding().encode(
                                        color.asDoubleFloatingPoint().dividedBy(255.0).times(view.getIncidentRadiance(index).asVector4(1.0))).rounded());
                        }
                        validation.accept(rmse);
                    }
                }
            }
        }
    }

    private static @NotNull ColorArrayImage renderGroundTruth(
        @NotNull View view, @NotNull DrawableResource<OpenGLContext> groundTruthDrawable, @NotNull ReadableFramebuffer<OpenGLContext> groundTruthFBO)
    {
        groundTruthDrawable.program().setUniform("model_view", view.getCameraPose());
        groundTruthDrawable.program().setUniform("projection", view.getProjectionMatrix());
        groundTruthDrawable.program().setUniform("reconstructionCameraPos",
            view.getCameraPoseInverse().getColumn(3).getXYZ());
        groundTruthDrawable.program().setUniform("reconstructionLightPos",
            view.getCameraPoseInverse().times(view.getLightPosition().asPosition()).getXYZ());
        groundTruthDrawable.program().setUniform("reconstructionLightIntensity", view.getLightIntensity());

        groundTruthFBO.clearColorBuffer(0, 0, 0, 0, 0);
        groundTruthFBO.clearDepthBuffer();
        groundTruthDrawable.draw(groundTruthFBO);

        float[] groundTruth = groundTruthFBO.getTextureReaderForColorAttachment(0).readFloatingPointRGBA();
        return new ColorArrayImage(groundTruth, 256, 256);
    }

    @SuppressWarnings("unused")
    private void testFitSynthetic(@NotNull ViewSet viewSet, Function<ProgramBuilder<OpenGLContext>, ProgramBuilder<OpenGLContext>> injectDefines,
                                  @NotNull Consumer<ReadonlyTextureResources<? extends Context<?>>> fitValidation, @NotNull Consumer<ReadonlyColorAppearanceRMSE> rmseValidation, @NotNull String testName)
    {
        try (GraphicsResourcesAnalytic<OpenGLContext> resources = new GraphicsResourcesAnalytic<>(context, viewSet, potatoGeometry, injectDefines))
        {
            // TODO not yet tested
            File outputDirectory = new File(TEST_OUTPUT_DIR, testName);
            outputDirectory.mkdirs();

            GeneralSettingsModel settings = new SimpleGeneralSettingsModel();
            DefaultSettings.applyGlobalDefaults(settings);
            SpecularFitSettings specularFitSettings = new SpecularFitSettings(512, 512, 256, 256);
            BasisOptimizationSettings basisOptimizationSettings = new BasisOptimizationSettings();

            // Perform the specular fit
            BasisAndTexturesOptimizationProcess specularFitProcess =
                new BasisAndTexturesOptimizationProcess(specularFitSettings, basisOptimizationSettings, outputDirectory);
            try (SpecularFitOptimizable<OpenGLContext> specularFit = specularFitProcess.optimizeFit(resources, progressMonitor))
            {
                fitValidation.accept(specularFit);

                specularFitProcess.reconstructAll(resources,
                    (view, rmse) ->
                    {
                        if (SAVE_TEST_IMAGES)
                        {
                            try
                            {
                                view.getReconstructionFramebuffer().getTextureReaderForColorAttachment(0).saveToFile("PNG",
                                    new File(outputDirectory, ImageFinder.getImageFileNameWithExtension(
                                        view.getView().getImageFile().getName(), "png")),
                                    // Luminance encoding expects [0, 1] range, but encodes in [0, 255] range.
                                    // Tonemapper parameter taken by saveToFile assumes both are [0, 255]
                                    (color, index) -> resources.getViewSet().getLuminanceEncoding().encode(
                                        color.asDoubleFloatingPoint().dividedBy(255.0).times(view.getIncidentRadiance(index).asVector4(1.0))).rounded());
                            }
                            catch (IOException e)
                            {
                                throw new UncheckedIOException(e);
                            }
                        }

                        rmseValidation.accept(rmse);
                    });
            }
        }
        catch (UserCancellationException e)
        {
            fail("Unexpected user cancellation.", e);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private void testFitMetashape(String cameras, String geometry, String imageDirectory,
                                  @NotNull Consumer<ReadonlyColorAppearanceRMSE> validation, @NotNull String testName) throws Exception
    {
        ClassLoader classLoader = getClass().getClassLoader();
        LoadOptionsModel imageLoadOptions = new SimpleLoadOptionsModel();
        imageLoadOptions.setColorImagesRequested(false); // don't generate/load preview images; not needed for this test

        ViewSetLoadOptions viewSetLoadOptions = new ViewSetLoadOptions();
        viewSetLoadOptions.setGeometryFile(
            new File(Objects.requireNonNull(classLoader.getResource(geometry), "Could not find geometry for testing.").toURI()));
        viewSetLoadOptions.getMainDirectories().setFullResImageDirectory(
            new File(Objects.requireNonNull(classLoader.getResource(imageDirectory), "Could not find image directory for testing.").toURI()));
        viewSetLoadOptions.getMainDirectories().setFullResImagesNeedUndistort(true);

        try (GraphicsResourcesImageSpace<OpenGLContext> resources = GraphicsResourcesImageSpace.getBuilderForContext(context)
                .setImageLoadOptions(imageLoadOptions)
                .setProgressMonitor(progressMonitor)
                .loadLooseFiles(
                    new File(Objects.requireNonNull(classLoader.getResource(cameras),
                        "Could not find Metashape cameras file for testing.").toURI()),
                    viewSetLoadOptions)
                .create())
        {
            resources.getViewSet().setAllLightIntensities(resources.determineGlobalLightIntensity());
            testFit(resources, validation, testName);
        }
    }

    @SuppressWarnings("unused")
    private void testFitVSET(@NotNull File viewSetFile, @NotNull Consumer<ReadonlyColorAppearanceRMSE> validation, @NotNull String testName) throws MeshImportException
    {
        LoadOptionsModel loadOptions = new SimpleLoadOptionsModel();
        loadOptions.setColorImagesRequested(false); // don't generate/load preview images; not needed for this test
        try (GraphicsResourcesImageSpace<OpenGLContext> resources = GraphicsResourcesImageSpace.getBuilderForContext(context)
            .setImageLoadOptions(loadOptions)
            .setProgressMonitor(progressMonitor)
            .loadVSETFile(viewSetFile, viewSetFile.getParentFile())
            .create())
        {
            resources.getViewSet().setAllLightIntensities(resources.determineGlobalLightIntensity());
            testFit(resources, validation, testName);
        }
        catch (UserCancellationException e)
        {
            fail("Unexpected user cancellation.", e);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private void testFit(@NotNull ReadonlyImageBasedGraphicsResources<OpenGLContext> resources, @NotNull Consumer<ReadonlyColorAppearanceRMSE> validation, @NotNull String testName)
        throws IOException, UserCancellationException
    {
        // TODO not yet tested
        File outputDirectory = new File(TEST_OUTPUT_DIR, testName);
        outputDirectory.mkdirs();

        GeneralSettingsModel settings = new SimpleGeneralSettingsModel();
        DefaultSettings.applyGlobalDefaults(settings);
        SpecularFitSettings specularFitSettings = new SpecularFitSettings(512, 512, 256, 256);
        specularFitSettings.getImageCacheSettings().setCacheParentDirectory(new File (outputDirectory, "cache"));
        BasisOptimizationSettings basisOptimizationSettings = new BasisOptimizationSettings();

        // Perform the specular fit
        BasisAndTexturesOptimizationProcess specularFitProcess =
            new BasisAndTexturesOptimizationProcess(specularFitSettings, basisOptimizationSettings, outputDirectory);

        try (var ignored = specularFitProcess.optimizeFitWithCache(resources, progressMonitor))
        {
            LOG.debug("Texture optimization completed.");
        }

        specularFitProcess.reconstructAll(resources,
            (view, rmse) ->
            {
                if (SAVE_TEST_IMAGES)
                {
                    try
                    {
                        view.getReconstructionFramebuffer().getTextureReaderForColorAttachment(0).saveToFile("PNG",
                            new File(outputDirectory, ImageFinder.getImageFileNameWithExtension(
                                view.getView().getImageFile().getName(), "png")),
                            // Luminance encoding expects [0, 1] range, but encodes in [0, 255] range.
                            // Tonemapper parameter taken by saveToFile assumes both are [0, 255]
                            (color, index) -> resources.getViewSet().getLuminanceEncoding().encode(
                                color.asDoubleFloatingPoint().dividedBy(255.0).times(view.getIncidentRadiance(index).asVector4(1.0))).rounded());
                    }
                    catch (IOException e)
                    {
                        throw new UncheckedIOException(e);
                    }
                }

                validation.accept(rmse);
            });
    }
}