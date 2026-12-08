package com.sbancuz.plannh.mixins;

import java.util.List;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.sbancuz.plannh.gui.FlowchartScreen;
import com.sbancuz.plannh.gui.node.RecipeWidgetAccessor;
import com.sbancuz.plannh.gui.node.StackDrawer;
import com.sbancuz.plannh.nei.PlanOverlayHandler;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiRecipeButton;
import codechicken.nei.recipe.HandlerInfo;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.widget.RecipeGroup;
import codechicken.nei.recipe.widget.RecipeWidget;

@Mixin(value = RecipeWidget.class, remap = false)
public abstract class RecipeWidgetMixin implements RecipeWidgetAccessor {

    @Shadow
    protected boolean update;
    @Shadow
    @Final
    protected HandlerInfo handlerInfo;
    @Shadow
    @Final
    protected RecipeGroup group;
    @Shadow
    @Final
    protected IRecipeHandler handler;

    @Shadow
    private GuiRecipe<?> getGuiRecipe() {
        throw new AssertionError();
    }

    // create separate lists for all widgets so they are separate from the recipe handler
    @Unique
    private List<PositionedStack> plannh$inputs;

    @Unique
    private List<PositionedStack> plannh$outputs;

    @Unique
    private StackDrawer plannh$stackDrawer;

    @Inject(method = "getCyclingStacks", at = @At("HEAD"), cancellable = true)
    private void plannh$getInputs(CallbackInfoReturnable<List<PositionedStack>> cir) {
        if (plannh$inputs != null) {
            cir.setReturnValue(plannh$inputs);
        }
    }

    @Inject(method = "getOutputs", at = @At("HEAD"), cancellable = true)
    private void plannh$getOutputs(CallbackInfoReturnable<List<PositionedStack>> cir) {
        if (plannh$outputs != null) cir.setReturnValue(plannh$outputs);
    }

    @Inject(method = "drawItem", at = @At("HEAD"), cancellable = true)
    private void plannh$drawItem(PositionedStack stack, int x, int y, int shift, boolean input, CallbackInfo ci) {
        if (plannh$stackDrawer != null && plannh$stackDrawer.drawStack(stack)) ci.cancel();
    }

    // `GuiOverlayButton.drawItemOverlay()` marks the inputs missing from the inventory. In widget mode,
    // `RecipeWidget.draw()` calls `drawItemOverlay()` on each frame. `RecipeAreaWidget` doesn't draw the buttons of a
    // recipe
    @Inject(method = "getRecipeButtons", at = @At("HEAD"), cancellable = true)
    private void plannh$getRecipeButtons(CallbackInfoReturnable<List<GuiRecipeButton>> cir) {
        if (plannh$inputs != null) cir.setReturnValue(List.of());
    }

    // NEI gives a recipe without outputs, such as a generator fuel, no buttons. The planner still adds one that its
    // saved recipe id can find again
    @ModifyExpressionValue(
        method = "createButtons",
        at = @At(value = "INVOKE", target = "Ljava/util/List;isEmpty()Z"))
    private boolean plannh$keepPlannerButtons(final boolean noOutputs, @Local(argsOnly = true) final int member) {
        if (!noOutputs) return false;

        final GuiRecipe<?> gui = getGuiRecipe();
        final boolean inPlanner = gui != null && gui.firstGui instanceof final GuiContainerWrapper wrapper
            && wrapper.getScreen() instanceof FlowchartScreen;
        return !inPlanner || !PlanOverlayHandler.canResolve(handler, group.getRecipeIndex(member));
    }

    @Override
    public void plannh$setUpdate(boolean update) {
        this.update = update;
    }

    @Override
    public HandlerInfo plannh$getHandlerInfo() {
        return handlerInfo;
    }

    @Override
    public void plannh$setInputs(List<PositionedStack> inputs) {
        plannh$inputs = inputs;
    }

    @Override
    public void plannh$setOutputs(List<PositionedStack> outputs) {
        plannh$outputs = outputs;
    }

    @Override
    public void plannh$setStackDrawer(StackDrawer drawer) {
        plannh$stackDrawer = drawer;
    }
}
