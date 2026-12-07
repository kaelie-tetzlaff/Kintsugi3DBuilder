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

package kintsugi3d.fx.multithread;

import javafx.application.Platform;
import kintsugi3d.builder.state.shader.ActiveShaderModel;
import kintsugi3d.builder.state.shader.ShaderInfo;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

public class SynchronizedActiveShaderModel implements ActiveShaderModel
{
    private final @NotNull ActiveShaderModel base;

    private final @NotNull NotNullSynchronizedValue<@NotNull ShaderInfo> activeShader;

    public SynchronizedActiveShaderModel(@NotNull ActiveShaderModel base)
    {
        this.base = base;
        activeShader = NotNullSynchronizedValue.createFromFunctions(base::getActiveShader, base::setActiveShader);
    }

    @Override
    public final @NotNull ShaderInfo getActiveShader()
    {
        return activeShader.getValue();
    }

    @Override
    public final void registerHandler(Consumer<ShaderInfo> shaderHandler)
    {
        Platform.runLater(() -> base.registerHandler(shaderHandler));
    }

    @Override
    public final void setActiveShader(@NotNull ShaderInfo shaderInfo)
    {
        activeShader.setValue(shaderInfo);
    }
}
