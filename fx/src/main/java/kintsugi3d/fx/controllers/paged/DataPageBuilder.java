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

public class DataPageBuilder<InType, OutType, FinishType> extends SimplePageBuilder<InType, OutType, FinishType>
{
    DataPageBuilder(Page<? super InType, OutType> page, PageFrameController frameController, Supplier<FinishType> finisher)
    {
        super(page, frameController, finisher);
    }

    @Override
    public final <ControllerType extends NonSupplierPageController<? super OutType>>
    @NotNull SimplePageBuilder<OutType, OutType, FinishType> then(
        @NotNull String fxmlPath, @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        return then(fxmlPath, SimpleDataReceiverPage<OutType, ControllerType>::new, controllerConstructorOverride);
    }

    @Override
    public final <ControllerType extends NonSupplierPageController<? super OutType>>
    @NotNull SimplePageBuilder<OutType, OutType, FinishType> then(@NotNull String fxmlPath)
    {
        return this.<ControllerType>then(fxmlPath, null);
    }

    @Override
    public final <ControllerType extends PageSelectionPageController<OutType>>
    @NotNull PageSelectionPageBuilder<? super OutType, FinishType> thenSelect(
        @NotNull String prompt, @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        return thenSelect(prompt, SimplePageSelectionPage<OutType, ControllerType>::new, controllerConstructorOverride);
    }

    @Override
    public final <ControllerType extends PageSelectionPageController<OutType>>
    @NotNull PageSelectionPageBuilder<? super OutType, FinishType> thenSelect(String prompt)
    {
        return thenSelect(prompt, SimplePageSelectionPage<OutType, ControllerType>::new, null);
    }

    @Override
    public final <ControllerType extends NonSupplierSelectionPageController<? super OutType>>
    @NotNull SimplePageBuilder<OutType, OutType, FinishType> thenSelectionPage(@NotNull Supplier<ControllerType> controllerConstructor)
    {
        return then(SELECTION_PAGE_FXML, controllerConstructor);
    }
}
