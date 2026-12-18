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

package kintsugi3d.builder.rendering;

import kintsugi3d.builder.state.shader.ShaderInfo;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.core.FramebufferSize;
import kintsugi3d.gl.interactive.CancellableConsumer;
import kintsugi3d.gl.interactive.InteractiveRenderable;
import kintsugi3d.gl.window.FramebufferCanvas;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

public interface RenderableManager<ContextType extends Context<ContextType>, RenderableType extends InteractiveRenderable<ContextType>>
    extends InteractiveRenderable<ContextType>
{
    boolean isRenderableLoaded();
    @Nullable RenderableType getMainRenderable();

    /**
     * Requests a callback to be invoked as soon as an instance is available.
     * If an instance is currently loaded, it will be invoked immediately, on the current thread.
     * Otherwise, it will be invoked when the instance has finished loading.
     * The callbacks will be cleared after being invoked and also when a project is closed (via unload()),
     * regardless of whether loading was successful to the point ot the callbacks being invoked.
     * In other words, a callback is not guaranteed to be invoked, and will not be if unload() is called
     * after the callback is registered but before an instance becomes available.
     * Callbacks that are expected to be invoked on a later instance should be registered after unloading the previous instance.
     *
     * @param callback to add
     * @return true if the callback was invoked immediately, false if it was added to the list of callbacks to be invoked later
     */
    boolean tryRunNowOtherwiseWhenLoaded(CancellableConsumer<@NotNull RenderableType> callback);

    void clearRenderableLoadCallbacks();

    void addRenderView(ShaderInfo shader, FramebufferSize viewSize,
                       int safeLeftPadding, int safeTopPadding, int safeRightPadding, int safeBottomPadding,
                       Consumer<FramebufferCanvas<?>> framebufferCallback);
    void removeRenderView(ShaderInfo shader);
}
