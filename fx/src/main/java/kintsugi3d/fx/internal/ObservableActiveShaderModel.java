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

package kintsugi3d.fx.internal;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import kintsugi3d.builder.state.shader.ActiveShaderModel;
import kintsugi3d.builder.state.shader.ShaderInfo;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.function.Consumer;

public class ObservableActiveShaderModel implements ActiveShaderModel
{
    private final ObjectProperty<ShaderInfo> userShader = new SimpleObjectProperty<>();

    private final Collection<Consumer<ShaderInfo>> shaderHandlers = new ArrayList<>(1);

    public final @NotNull ObjectProperty<ShaderInfo> getUserShaderProperty()
    {
        return userShader;
    }

    @Override
    public final ShaderInfo getActiveShader()
    {
        return userShader.get();
    }

    @Override
    public final void registerHandler(Consumer<ShaderInfo> shaderHandler)
    {
        shaderHandlers.add(shaderHandler);
    }

    @Override
    public final void setActiveShader(@NotNull ShaderInfo shaderInfo)
    {
        userShader.set(shaderInfo);

        for (var shaderHandler : shaderHandlers)
        {
            shaderHandler.accept(shaderInfo);
        }
    }
}
