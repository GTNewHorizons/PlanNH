package com.sbancuz.plannh.data.flowchart;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import com.sbancuz.plannh.PlanNH;
import com.sbancuz.plannh.api.RecipePropertyAPI;
import com.sbancuz.plannh.data.MachineConfig;
import com.sbancuz.plannh.data.MachineProfile;
import com.sbancuz.plannh.data.RecipeContext;
import com.sbancuz.plannh.data.effect.EffectResult;
import com.sbancuz.plannh.data.properties.RecipeProperty;
import com.sbancuz.plannh.data.setting.Settings;

import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.ICraftingHandler;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.RecipeHandlerRef;
import lombok.Getter;
import lombok.Setter;

@Getter
public class Node extends GraphData {

    public static final String TYPE = "node";

    private final Map<Integer, ItemStack> inputConfigurations = new HashMap<>();
    private Map<Integer, ItemStack> outputConfigurations = new HashMap<>();

    // needed for coloring to be machine specific
    private final String machineName;
    private final Recipe.RecipeId recipeId;

    private MachineConfig machineConfig;

    @Setter
    private transient boolean settingsOpen = true;

    @Setter
    private transient boolean propertiesOpen = true;

    private transient MachineProfile selectedProfile;
    private transient List<MachineProfile> availableProfiles = List.of();
    private transient RecipeContext context = RecipeContext.builder()
        .build();
    @Nullable
    private transient RecipeHandlerRef handlerRef;
    private transient boolean initialized;

    public Node(IRecipeHandler handler, int recipeIndex) {
        super(UUID.randomUUID());
        recipeId = recipeIndex < 0 || recipeIndex >= handler.numRecipes() ? null
            : Recipe.RecipeId.of(handler, recipeIndex);
        machineName = handler.getRecipeName()
            .trim();
        machineConfig = new MachineConfig((MachineProfile) null);
        header = machineName;
        init();
    }

    private Node(final Node source) {
        super(source.id);
        machineName = source.machineName;
        recipeId = source.recipeId;
        machineConfig = source.machineConfig == null ? null : new MachineConfig(source.machineConfig);
        selectedProfile = source.selectedProfile;
        availableProfiles = source.availableProfiles;
        handlerRef = source.handlerRef;
        source.inputConfigurations.forEach((index, stack) -> inputConfigurations.put(index, stack.copy()));
        source.outputConfigurations.forEach((index, stack) -> outputConfigurations.put(index, stack.copy()));
    }

    /** Extracts only into a detached candidate; callers publish it after this completes. */
    private void readRecipe(final boolean restoreConfigurations) {
        if (!restoreConfigurations) {
            inputConfigurations.clear();
            outputConfigurations.clear();
        }
        final RecipeContext recipe = selectedProfile.getRecipeContext(handlerRef);
        for (final boolean input : new boolean[] { true, false }) {
            final List<Port<?>> ports = input ? recipe.inputs() : recipe.outputs();
            final Map<Integer, ItemStack> configurations = input ? inputConfigurations : outputConfigurations;
            configurations.keySet()
                .removeIf(
                    index -> index < 0 || index >= ports.size()
                        || ports.get(index)
                            .listAlternatives(0)
                            .size() <= 1);
        }
        context = recipe.withPicks(inputConfigurations, outputConfigurations);
    }

    private void applyRecipe(final Node candidate) {
        context = candidate.context;
        machineConfig = candidate.machineConfig;
        handlerRef = candidate.handlerRef;
        availableProfiles = candidate.availableProfiles;
        selectedProfile = candidate.selectedProfile;
        inputConfigurations.clear();
        inputConfigurations.putAll(candidate.inputConfigurations);
        outputConfigurations = candidate.outputConfigurations;
    }

    public boolean isAvailable() {
        return selectedProfile != null;
    }

    public RecipeContext recipeContext() {
        return context;
    }

    public List<Port<?>> getInputs() {
        return context.inputs();
    }

    public List<Port<?>> getOutputs() {
        return context.outputs();
    }

    public Map<RecipeProperty<?>, Object> getProperties() {
        return context.properties();
    }

    public Map<RecipeProperty<?>, Object> displayProperties(final EffectResult effect) {
        final Map<RecipeProperty<?>, Object> values = new HashMap<>(getProperties());
        values.putAll(effect.properties());
        return values;
    }

    public int configuredCopies() {
        return machineConfig.isCopiesTargeted() ? machineConfig.getCopies()
            .copies()
            : isAvailable() ? machineConfig.getProfile()
                .value(Settings.MACHINES, machineConfig, recipeContext())
                : machineConfig.getOrDefault(Settings.MACHINES);
    }

    public EffectResult computeEffect() {
        if (!isAvailable()) throw new IllegalStateException("Machine profile is unavailable");
        return machineConfig.computeEffect(recipeContext());
    }

    /**
     * Show port {@code index} as {@code itemStack}, and read the recipe again. The {@code itemStack} is one of
     * {@link Port#listAlternatives}. When {@code itemStack} is {@code null}, NEI cycles the port through the
     * alternatives.
     *
     * @throws IllegalStateException when the machine profile of this node is unavailable
     */
    public void configurePort(final boolean input, final int index, @Nullable final ItemStack itemStack) {
        if (!isAvailable()) throw new IllegalStateException("Machine profile is unavailable");
        final Node candidate = new Node(this);
        final Map<Integer, ItemStack> configurations = input ? candidate.inputConfigurations
            : candidate.outputConfigurations;
        if (itemStack == null) configurations.remove(index);
        else configurations.put(index, itemStack);

        candidate.readRecipe(true);
        applyRecipe(candidate);
    }

    /** Selects an explicit picker entry, publishing the extracted recipe only after it succeeds. */
    public boolean selectProfile(final int idx) {
        if (handlerRef == null || idx < 0 || idx >= availableProfiles.size()) return false;

        final Node candidate = new Node(this);
        candidate.selectedProfile = availableProfiles.get(idx);
        candidate.machineConfig.selectProfile(candidate.selectedProfile);

        candidate.readRecipe(false);

        applyRecipe(candidate);
        return true;
    }

    public void init() {
        if (initialized) return;
        initialized = true;
        // graphs saved before output picks don't have `outputConfigurations`
        if (outputConfigurations == null) outputConfigurations = new HashMap<>();
        // NEI loads the pick of an item that isn't in the pack as `null`, such as a GT cell without GT
        inputConfigurations.values()
            .removeIf(Objects::isNull);
        outputConfigurations.values()
            .removeIf(Objects::isNull);
        context = RecipeContext.builder()
            .build();
        availableProfiles = List.of();
        selectedProfile = null;
        handlerRef = null;
        try {
            if (recipeId == null) return;
            final RecipeHandlerRef ref = RecipeHandlerRef.of(recipeId);
            if (ref == null) {
                logUnresolvedRecipe();
                return;
            }

            availableProfiles = RecipePropertyAPI.getProfiles(ref.handler, ref.recipeIndex);

            handlerRef = ref;
            if (availableProfiles.isEmpty()) {
                PlanNH.LOG.warn(
                    "node.unavailable.no_profiles node={} machine={} handler={}",
                    id,
                    machineName,
                    ref.handler.getHandlerId());
                return;
            }
            int index = 0;
            if (machineConfig != null && machineConfig.getProfileId() != null) {
                index = -1;
                for (int i = 0; i < availableProfiles.size(); i++) {
                    if (availableProfiles.get(i)
                        .id()
                        .equals(machineConfig.getProfileId())) {
                        index = i;
                        break;
                    }
                }
                // Keep a missing saved machine unavailable rather than calculate with another machine's settings.
                if (index < 0) {
                    PlanNH.LOG.warn(
                        "node.unavailable.profile_missing node={} machine={} saved={} available={}",
                        id,
                        machineName,
                        machineConfig.getProfileId(),
                        availableProfiles.stream()
                            .map(MachineProfile::id)
                            .toList());
                    return;
                }
            }

            final Node candidate = new Node(this);
            candidate.handlerRef = ref;
            candidate.selectedProfile = availableProfiles.get(index);
            if (candidate.machineConfig == null) {
                candidate.machineConfig = new MachineConfig(candidate.selectedProfile);
            } else {
                // Resolving the transient profile on load must not reset saved user overrides.
                candidate.machineConfig.setProfile(candidate.selectedProfile);
            }
            candidate.readRecipe(true);
            applyRecipe(candidate);
        } catch (final Exception | LinkageError failure) {
            PlanNH.LOG.warn("Recipe initialization failed for node {} ({})", id, machineName, failure);
        }
    }

    private void logUnresolvedRecipe() {
        final String handlerName = recipeId.getHandlerName();
        final boolean isHandlerRegistered = Stream
            .concat(GuiCraftingRecipe.craftinghandlers.stream(), GuiCraftingRecipe.serialCraftingHandlers.stream())
            .anyMatch(
                handler -> GuiRecipeTab.getHandlerInfo(handler)
                    .getHandlerName()
                    .equals(handlerName));

        int recipesForResult = 0;
        if (recipeId.getResult() != null) {
            for (final ICraftingHandler handler : GuiCraftingRecipe
                .getCraftingHandlers("recipeId", recipeId.getResult(), recipeId)) {
                recipesForResult += handler.numRecipes();
            }
        }

        PlanNH.LOG.warn(
            "node.unavailable.recipe_not_found node={} machine={} handlerRegistered={} recipesForResult={} recipeId={}",
            id,
            machineName,
            isHandlerRegistered,
            recipesForResult,
            recipeId.toJsonObject());
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public boolean invalid() {
        return super.invalid() || machineName == null
            || inputConfigurations == null
            || recipeId == null
            || machineConfig == null;
    }

    /** Creates a detached node from a recipe identity and extracted data, without resolving a handler. */
    public Node(final UUID id, final String name, final int x, final int y, final MachineProfile profile,
        final Recipe.RecipeId recipeId, final RecipeContext context) {
        super(id);
        this.x = x;
        this.y = y;
        this.machineConfig = new MachineConfig(profile);
        this.context = context;
        selectedProfile = profile;
        availableProfiles = List.of(profile);
        this.recipeId = recipeId;
        machineName = name;
        initialized = true;
    }
}
