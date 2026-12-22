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

package kintsugi3d.fx.controllers.paged;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public class NonDataPageBuilder<FinishType> extends SimplePageBuilder<Object, Object, FinishType>
{
    NonDataPageBuilder(Page<Object, Object> page, PageFrameController frameController, Supplier<FinishType> finisher)
    {
        super(page, frameController, finisher);
    }

    @Override
    public final <ControllerType extends NonSupplierPageController<? super Object>>
    @NotNull NonDataPageBuilder<FinishType> then(@NotNull String fxmlPath, Supplier<ControllerType> controllerConstructorOverride)
    {
        return thenNonData(fxmlPath, controllerConstructorOverride);
    }

    @Override
    public final <ControllerType extends NonSupplierPageController<? super Object>>
    @NotNull NonDataPageBuilder<FinishType> then(@NotNull String fxmlPath)
    {
        return this.<ControllerType>thenNonData(fxmlPath);
    }

    @Override
    public final <ControllerType extends PageSelectionPageController<Object>>
    @NotNull NonDataPageSelectionPageBuilder<FinishType> thenSelect(String prompt, @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        return thenSelectNonData(prompt, controllerConstructorOverride);
    }

    @Override
    public final @NotNull NonDataPageSelectionPageBuilder<FinishType> thenSelect(String prompt)
    {
        return this.<PageSelectionPageController<Object>>thenSelect(prompt, null);
    }

    @Override
    public final <ControllerType extends NonSupplierSelectionPageController<? super Object>>
    @NotNull NonDataPageBuilder<FinishType> thenSelectionPage(@NotNull Supplier<ControllerType> controllerConstructor)
    {
        return then(SELECTION_PAGE_FXML, controllerConstructor);
    }
}
