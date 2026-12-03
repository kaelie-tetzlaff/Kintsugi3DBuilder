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

package kintsugi3d.gl.builders.base;

import kintsugi3d.gl.builders.ProgramBuilder;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.core.Shader;
import kintsugi3d.gl.core.ShaderType;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.*;

public abstract class ProgramBuilderBase<ContextType extends Context<ContextType>> implements ProgramBuilder<ContextType> 
{
    public final ContextType getContext()
    {
        return context;
    }

    @FunctionalInterface
    private interface ShaderSupplier<ContextType extends Context<ContextType>>
    {
        Shader<ContextType> get() throws IOException;
    }

    private final ContextType context;
    private final @NotNull List<ShaderSupplier<ContextType>> shaderBuilders;

    private final @NotNull Map<String, Object> defines;

    protected ProgramBuilderBase(ContextType context)
    {
        this.context = context;
        shaderBuilders = new ArrayList<>(2);
        defines = new HashMap<>(16);
    }

    protected final @NotNull Iterable<Shader<ContextType>> compileShaders() throws IOException
    {
        Collection<Shader<ContextType>> shaders = new ArrayList<>(shaderBuilders.size());
        for (ShaderSupplier<ContextType> shaderBuilder : shaderBuilders)
        {
            shaders.add(shaderBuilder.get());
        }
        return shaders;
    }

    @Override
    public final @NotNull ProgramBuilder<ContextType> define(String key, Object value)
    {
        defines.put(key, value);
        return this;
    }

    @Override
    public final @NotNull ProgramBuilder<ContextType> addShader(@NotNull Shader<ContextType> shader)
    {
        shaderBuilders.add(() -> shader);
        return this;
    }

    @Override
    public final @NotNull ProgramBuilder<ContextType> addShader(ShaderType type, @NotNull File shaderFile)
    {
        shaderBuilders.add(() -> context.createShader(type, shaderFile, new HashMap<>(defines)) );

        return this;
    }

    @Override
    public final @NotNull ProgramBuilder<ContextType> addShader(ShaderType type, @NotNull String shaderSource)
    {
        shaderBuilders.add(() -> context.createShader(type, shaderSource));
        return this;
    }

    @Override
    public final @NotNull Map<String, Object> getDefines()
    {
        return Collections.unmodifiableMap(defines);
    }
}
