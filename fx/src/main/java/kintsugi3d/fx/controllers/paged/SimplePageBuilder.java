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

import javafx.fxml.FXMLLoader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;
import java.util.function.Supplier;

public abstract class SimplePageBuilder<InType, OutType, FinishType> extends PageBuilder<FinishType>
{
    private final Page<? super InType, OutType> page;

    SimplePageBuilder(Page<? super InType, OutType> page, PageFrameController frameController, Supplier<FinishType> finisher)
    {
        super(frameController, finisher);
        this.page = page;
    }

    @Override
    public final Page<? super InType, OutType> getPage()
    {
        return page;
    }

    public final <PageType extends Page<? super OutType, NextOutType>, NextOutType>
    FinishType join(PageType joinPage)
    {
        page.setNextPage(joinPage);
        return getFinisher().get();
    }

    public final <PageType extends Page<? super OutType, NextOutType>, NextOutType, ControllerType extends PageController<?>>
    @NotNull SimplePageBuilder<OutType, NextOutType, FinishType> then(@NotNull String fxmlPath, @NotNull Function<FXMLLoader, PageType> pageConstructor,
                                                                      @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        PageType nextPage = getFrameController().createPage(fxmlPath, pageConstructor, controllerConstructorOverride);
        page.setNextPage(nextPage);
        return new DataPageBuilder<>(nextPage, getFrameController(), getFinisher());
    }

    public final <PageType extends Page<? super OutType, NextOutType>, NextOutType>
    @NotNull SimplePageBuilder<OutType, NextOutType, FinishType> then(@NotNull String fxmlPath, @NotNull Function<FXMLLoader, PageType> pageConstructor)
    {
        return then(fxmlPath, pageConstructor, null);
    }

    public abstract <ControllerType extends NonSupplierPageController<? super OutType>>
    SimplePageBuilder<OutType, OutType, FinishType> then(String fxmlPath, Supplier<ControllerType> controllerConstructorOverride);

    @SuppressWarnings("unused") // Suppress warnings about ControllerType being unused -- we need it here to force type checking.
    public abstract <ControllerType extends NonSupplierPageController<? super OutType>>
    SimplePageBuilder<OutType, OutType, FinishType> then(String fxmlPath);

    public final <ControllerType extends NonSupplierPageController<? super Object>>
    @NotNull NonDataPageBuilder<FinishType> thenNonData(@NotNull String fxmlPath, @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        SimpleNonDataPage<ControllerType> nextPage =
            getFrameController().createPage(fxmlPath, SimpleNonDataPage<ControllerType>::new, controllerConstructorOverride);
        page.setNextPage(nextPage);
        return new NonDataPageBuilder<>(nextPage, getFrameController(), getFinisher());
    }

    public final <ControllerType extends NonSupplierPageController<? super Object>>
    @NotNull NonDataPageBuilder<FinishType> thenNonData(@NotNull String fxmlPath)
    {
        return this.<ControllerType>thenNonData(fxmlPath, null);
    }

    public final <PageType extends Page<? super OutType, NextOutType>, NextOutType, ControllerType extends SelectionPageController<?, ?>>
    @NotNull SimplePageBuilder<OutType, NextOutType, FinishType> thenSelectionPage(
        @NotNull Function<FXMLLoader, PageType> pageConstructor, Supplier<ControllerType> controllerConstructor)
    {
        return then(SELECTION_PAGE_FXML, pageConstructor, controllerConstructor);
    }

    public final <ControllerType extends NonSupplierSelectionPageController<? super OutType>>
    SimplePageBuilder<OutType, OutType, FinishType> thenSelectionPage(Supplier<ControllerType> controllerConstructor)
    {
        return then(SELECTION_PAGE_FXML, controllerConstructor);
    }

    public final <ControllerType extends NonSupplierSelectionPageController<? super Object>>
    @NotNull NonDataPageBuilder<FinishType> thenNonDataSelectionPage(Supplier<ControllerType> controllerConstructor)
    {
        return thenNonData(SELECTION_PAGE_FXML, controllerConstructor);
    }

    public final <PageType extends PageSelectionPage<OutType>, ControllerType extends PageController<OutType>>
    @NotNull PageSelectionPageBuilder<? super OutType, FinishType> thenSelect(String prompt, @NotNull Function<FXMLLoader, PageType> pageConstructor, @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        PageType nextPage = getFrameController().createPage(SELECTION_PAGE_FXML, pageConstructor, controllerConstructorOverride);
        nextPage.setPrompt(prompt);
        page.setNextPage(nextPage);
        return new DataPageSelectionPageBuilder<>(nextPage, getFrameController(), getFinisher());
    }

    public final <PageType extends PageSelectionPage<OutType>, ControllerType extends PageController<OutType>>
    @NotNull PageSelectionPageBuilder<? super OutType, FinishType> thenSelect(String prompt, @NotNull Function<FXMLLoader, PageType> pageConstructor)
    {
        return this.<PageType, ControllerType>thenSelect(prompt, pageConstructor, null);
    }

    public abstract <ControllerType extends PageSelectionPageController<OutType>>
    PageSelectionPageBuilder<? super OutType, FinishType> thenSelect(String prompt, Supplier<ControllerType> controllerConstructorOverride);

    @SuppressWarnings("unused") // Suppress warnings about ControllerType being unused -- we need it here to force type checking.
    public abstract <ControllerType extends PageSelectionPageController<OutType>>
    PageSelectionPageBuilder<? super OutType, FinishType> thenSelect(String prompt);

    protected final <ControllerType extends PageSelectionPageController<Object>>
    @NotNull NonDataPageSelectionPageBuilder<FinishType> thenSelectNonData(String prompt, @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        SimpleNonDataPageSelectionPage<ControllerType> nextPage = getFrameController().createPage(
            SELECTION_PAGE_FXML, SimpleNonDataPageSelectionPage<ControllerType>::new, controllerConstructorOverride);
        nextPage.setPrompt(prompt);
        page.setNextPage(nextPage);
        return new NonDataPageSelectionPageBuilder<>(nextPage, getFrameController(), getFinisher());
    }

    protected final @NotNull NonDataPageSelectionPageBuilder<FinishType> thenSelectNonData(String prompt)
    {
        return thenSelectNonData(prompt, null);
    }

    public final <PageType extends Page<? super Object, NextOutType>, NextOutType, ControllerType extends PageController<?>>
    @NotNull SimplePageBuilder<Object, NextOutType, SimplePageBuilder<InType, OutType, FinishType>>
    buildFallback(String label, @NotNull String fxmlPath, @NotNull Function<FXMLLoader, PageType> pageConstructor,
                  @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        PageType fallbackPage = getFrameController().createPage(fxmlPath, pageConstructor, controllerConstructorOverride);
        page.addFallbackPage(label, fallbackPage);
        return new DataPageBuilder<>(fallbackPage, getFrameController(), () -> this);
    }

    public final <PageType extends Page<? super Object, NextOutType>, NextOutType>
    @NotNull SimplePageBuilder<Object, NextOutType, SimplePageBuilder<InType, OutType, FinishType>>
    buildFallback(String label, @NotNull String fxmlPath, @NotNull Function<FXMLLoader, PageType> pageConstructor)
    {
        return buildFallback(label, fxmlPath, pageConstructor, null);
    }

    public final <ControllerType extends NonSupplierPageController<? super Object>>
    @NotNull NonDataPageBuilder<SimplePageBuilder<InType, OutType, FinishType>>
    buildFallback(String label, @NotNull String fxmlPath, @Nullable Supplier<ControllerType> controllerConstructorOverride)
    {
        SimpleNonDataPage<ControllerType> fallbackPage =
            getFrameController().createPage(fxmlPath, SimpleNonDataPage<ControllerType>::new, controllerConstructorOverride);
        page.addFallbackPage(label, fallbackPage);
        return new NonDataPageBuilder<>(fallbackPage, getFrameController(), () -> this);
    }

    public final <ControllerType extends NonSupplierPageController<? super Object>>
    @NotNull NonDataPageBuilder<SimplePageBuilder<InType, OutType, FinishType>> buildFallback(String label, @NotNull String fxmlPath)
    {
        return this.<ControllerType>buildFallback(label, fxmlPath, null);
    }

    public final <PageType extends Page<? super Object, NextOutType>, NextOutType>
    @NotNull SimplePageBuilder<InType, OutType, FinishType> joinFallback(String label, PageType joinPage)
    {
        page.addFallbackPage(label, joinPage);
        return this;
    }
}
