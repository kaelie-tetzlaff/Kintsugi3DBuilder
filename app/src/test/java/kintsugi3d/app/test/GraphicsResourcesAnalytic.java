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

import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.io.TextureLoadOptions;
import kintsugi3d.builder.resources.project.ColorAppearanceMode;
import kintsugi3d.builder.resources.project.GraphicsResourcesCommon;
import kintsugi3d.builder.resources.project.ImageBasedGraphicsResourcesBase;
import kintsugi3d.gl.builders.ProgramBuilder;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.core.DrawableResource;
import kintsugi3d.gl.core.Program;
import kintsugi3d.gl.geometry.GeometryMode;
import kintsugi3d.gl.geometry.VertexGeometry;
import org.jetbrains.annotations.NotNull;

import java.util.function.Function;

public class GraphicsResourcesAnalytic<ContextType extends Context<ContextType>> extends ImageBasedGraphicsResourcesBase<ContextType>
{
    private final Function<ProgramBuilder<ContextType>, ProgramBuilder<ContextType>> definesInjection;

    public GraphicsResourcesAnalytic(
        @NotNull ContextType context, @NotNull ViewSet viewSet, @NotNull VertexGeometry geometry,
        Function<ProgramBuilder<ContextType>, ProgramBuilder<ContextType>> definesInjection)
    {
        super(new GraphicsResourcesCommon<>(context, viewSet, geometry, new TextureLoadOptions()), true);
        this.definesInjection = definesInjection;
    }


    public GraphicsResourcesAnalytic(@NotNull ContextType context, @NotNull ViewSet viewSet, @NotNull VertexGeometry geometry)
    {
        this(context, viewSet, geometry, Function.identity());
    }

    @Override
    public final ProgramBuilder<ContextType> getShaderProgramBuilder()
    {
        // Determine shader defines here that do not typically change
        // and should apply globally as defaults, but only for analytic / "fake" source photos.
        // The shader will not reload automatically when these change.
        // The defines can be overridden by the actual shader.
        return definesInjection.apply(getCommonResources().getShaderProgramBuilder()
                .define("GEOMETRY_MODE", GeometryMode.PROJECT_3D_TO_2D) // should default to this, but just in case
                .define("GEOMETRY_TEXTURES_ENABLED", false) // should default to this, but just in case
                .define("COLOR_APPEARANCE_MODE", ColorAppearanceMode.ANALYTIC));
    }

    @Override
    public final void setupShaderProgram(@NotNull Program<ContextType> program)
    {
        getCommonResources().setupShaderProgram(program);
    }

    @Override
    public final @NotNull DrawableResource<ContextType> createDrawable(@NotNull Program<ContextType> program)
    {
        return getGeometryResources().createDrawable(program);
    }
}
