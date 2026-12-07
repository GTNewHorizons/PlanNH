package com.sbancuz.plannh.data.flowchart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.sbancuz.plannh.data.MachineConfig;
import com.sbancuz.plannh.data.MachineProfile;
import com.sbancuz.plannh.data.RecipeContext;
import com.sbancuz.plannh.data.effect.EffectResult;
import com.sbancuz.plannh.data.provider.ProviderTestFixture;

import codechicken.nei.PositionedStack;

/** The generated cases come from a {@link Random} with the constant {@code SEED}. */
class CellPortTest {

    private static final long SEED = 0x5EEDCE11L;
    private static final int GENERATED_CASES = 200;
    private static final double TOLERANCE = 1e-9;
    private static final double FLOAT_TOLERANCE = 1e-6;

    @BeforeAll
    static void initializeMinecraftFixture() {
        ProviderTestFixture.bootstrap();
    }

    @ParameterizedTest
    @MethodSource("litresAndCellSizes")
    void cellsTimesCellSizeIsTheFluidAmount(final long litres, final int litresPerCell) {
        final FluidPort fluid = newFluidPort(litres, cellForm(0, litresPerCell), 0, 0);
        final CellPort filled = CellPort.fillCells(fluid);

        final double filledCells = new EffectResult(1, 0, 1).quantity(true, 0, filled);
        assertEquals(litres, filledCells * litresPerCell, litres * TOLERANCE);
    }

    private static Stream<Arguments> litresAndCellSizes() {
        final Random random = new Random(SEED);
        final Stream<Arguments> generated = IntStream.range(0, GENERATED_CASES)
            .mapToObj(_ -> Arguments.of(1 + (long) random.nextInt(1_000_000), 1 + random.nextInt(16_000)));
        final Stream<Arguments> boundaries = LongStream.of(1, 143, 144, 145, 999, 1000, 1001)
            .boxed()
            .flatMap(
                litres -> Stream.of(Arguments.of(litres, 1), Arguments.of(litres, 144), Arguments.of(litres, 1000)));
        return Stream.concat(boundaries, generated);
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void eachSideHasOnePortForTheEmptyCellsOfTheOtherSide(final long seed) {
        final RecipeContext context = buildCellLayout(new Random(seed)).withPicks(Map.of(), Map.of());

        for (final boolean input : new boolean[] { true, false }) {
            final List<Port<?>> ports = input ? context.inputs() : context.outputs();
            final List<Port<?>> otherSide = input ? context.outputs() : context.inputs();
            final List<FluidPort> filledSources = new ArrayList<>();
            for (final Port<?> port : otherSide) {
                if (port instanceof CellPort cells && !cells.isEmpty()) filledSources.add(
                    cells.getSources()
                        .getFirst());
            }

            final List<CellPort> emptyPorts = new ArrayList<>();
            for (final Port<?> port : ports) {
                if (port instanceof CellPort cells && cells.isEmpty()) emptyPorts.add(cells);
            }
            assertEquals(filledSources.isEmpty() ? 0 : 1, emptyPorts.size());
            if (filledSources.isEmpty()) continue;
            assertSame(ports.getLast(), emptyPorts.getFirst());
            assertEquals(
                filledSources,
                emptyPorts.getFirst()
                    .getSources());
        }
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void emptyCellsPerCraftAreTheFilledCellsOfTheOtherSide(final long seed) {
        final Random random = new Random(seed);
        final RecipeContext context = buildCellLayout(random).withPicks(Map.of(), Map.of());
        final MachineProfile profile = MachineProfile.builder("cells")
            .effect((cfg, ctx) -> new EffectResult(10, 0, 1))
            .build();
        final EffectResult effect = new MachineConfig(profile).computeEffect(context);

        for (final boolean input : new boolean[] { true, false }) {
            final List<Port<?>> ports = input ? context.inputs() : context.outputs();
            double filledCells = 0;
            double emptyCells = 0;
            for (int i = 0; i < ports.size(); i++) {
                if (ports.get(i) instanceof CellPort cells && !cells.isEmpty())
                    filledCells += effect.quantity(input, i, cells);
            }
            final List<Port<?>> otherSide = input ? context.outputs() : context.inputs();
            for (int i = 0; i < otherSide.size(); i++) {
                if (otherSide.get(i) instanceof CellPort cells && cells.isEmpty())
                    emptyCells += effect.quantity(!input, i, cells);
            }
            // the mean chance of the port of empty cells is a float
            assertEquals(filledCells, emptyCells, Math.max(1, filledCells) * FLOAT_TOLERANCE);
        }
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void emptyCellWidgetsDontCoverAnotherPortWidget(final long seed) {
        assertEmptyCellsClearOfOtherPorts(buildCellLayout(new Random(seed)).withPicks(Map.of(), Map.of()));
    }

    @ParameterizedTest
    @MethodSource("leftEdges")
    void emptyCellWidgetsDontCoverEachOther(final int inputX, final int outputX) {
        final FluidPort input = newFluidPort(1000, cellForm(1, 1000), inputX, 0);
        final FluidPort output = newFluidPort(144, cellForm(2, 144), outputX, 0);
        final RecipeContext context = newContext(new ArrayList<>(List.of(input)), new ArrayList<>(List.of(output)));

        assertEmptyCellsClearOfOtherPorts(context.withPicks(Map.of(), Map.of()));
    }

    private static Stream<Arguments> leftEdges() {
        return Stream
            .of(Arguments.of(0, 0), Arguments.of(0, 17), Arguments.of(0, 18), Arguments.of(17, 0), Arguments.of(18, 0));
    }

    /**
     * Assert that the widget of each port of empty cells covers neither another port widget nor space left of or above
     * the stacks of the recipe. A port widget covers its stack and a border of 2 pixels.
     */
    private static void assertEmptyCellsClearOfOtherPorts(final RecipeContext context) {
        final int widgetSize = 18;
        final List<PositionedStack> emptyStacks = new ArrayList<>();
        final List<PositionedStack> otherStacks = new ArrayList<>();
        for (final Port<?> port : Stream.concat(
            context.inputs()
                .stream(),
            context.outputs()
                .stream())
            .toList()) {
            final boolean isEmptyCells = port instanceof CellPort cells && cells.isEmpty();
            (isEmptyCells ? emptyStacks : otherStacks).addAll(port.getAllStacks());
        }

        final int recipeLeft = otherStacks.stream()
            .mapToInt(stack -> stack.relx)
            .min()
            .orElse(0);
        for (final PositionedStack empty : emptyStacks) {
            assertTrue(empty.relx >= recipeLeft && empty.rely >= 0);
            for (final PositionedStack other : Stream.concat(otherStacks.stream(), emptyStacks.stream())
                .toList()) {
                if (other == empty) continue;
                final boolean overlapsX = empty.relx < other.relx + widgetSize && other.relx < empty.relx + widgetSize;
                final boolean overlapsY = empty.rely < other.rely + widgetSize && other.rely < empty.rely + widgetSize;
                assertTrue(!(overlapsX && overlapsY));
            }
        }
    }

    private static LongStream seeds() {
        final Random random = new Random(SEED);
        return LongStream.concat(LongStream.of(0, 1), random.longs(GENERATED_CASES));
    }

    /**
     * Return a context of item ports and fluid ports on both sides. The stacks are near each other on a grid of NEI
     * slots. Each fluid port is in cell form at random. A cell is 1000 litres, 144 litres, or a random amount.
     */
    private static RecipeContext buildCellLayout(final Random random) {
        final List<Port<?>> inputs = new ArrayList<>();
        final List<Port<?>> outputs = new ArrayList<>();
        int itemDamage = 0;
        for (int i = random.nextInt(8); i >= 0; i--) {
            final List<Port<?>> side = random.nextBoolean() ? inputs : outputs;
            final int x = random.nextInt(6) * 18 + random.nextInt(3);
            final int y = random.nextInt(4) * 18 + random.nextInt(3);
            itemDamage++;
            if (random.nextBoolean()) {
                side.add(Port.itemPort(new PositionedStack(new ItemStack(Items.dye, 1, itemDamage), x, y)));
                continue;
            }

            final int litresPerCell = switch (random.nextInt(3)) {
                case 0 -> 1000;
                case 1 -> 144;
                default -> 1 + random.nextInt(16_000);
            };
            final FluidPort fluid = newFluidPort(1 + random.nextInt(32_000), cellForm(itemDamage, litresPerCell), x, y);
            if (random.nextBoolean()) setCellForm(fluid, null);
            if (random.nextBoolean()) fluid.setChance(random.nextFloat());
            side.add(fluid);
        }
        return newContext(inputs, outputs);
    }

    private static FluidPort newFluidPort(final long litres, final CellForm cell, final int x, final int y) {
        final PositionedStack display = new PositionedStack(new ItemStack(Items.bucket), x, y);
        final FluidPort fluid = Port.fluid(new FluidStack(FluidRegistry.WATER, 1), litres, 1f, display);
        setCellForm(fluid, cell);
        return fluid;
    }

    /**
     * Put {@code fluid} in the cell form {@code cell}. {@link FluidPort#pick} sets the cell form only when GT is
     * loaded, and tests run without GT.
     */
    private static void setCellForm(final FluidPort fluid, @Nullable final CellForm cell) {
        try {
            final Field cellForm = FluidPort.class.getDeclaredField("cellForm");
            cellForm.setAccessible(true);
            cellForm.set(fluid, cell);
        } catch (final ReflectiveOperationException failure) {
            throw new AssertionError("FluidPort doesn't have the field of its cell form", failure);
        }
    }

    /**
     * Return a context of these ports. {@code RecipeContext.Builder} calls a mixin accessor of {@code PositionedStack},
     * and tests run without mixins.
     */
    private static RecipeContext newContext(final List<Port<?>> inputs, final List<Port<?>> outputs) {
        try {
            final Constructor<RecipeContext> constructor = RecipeContext.class
                .getDeclaredConstructor(Map.class, List.class, List.class);
            constructor.setAccessible(true);
            return constructor.newInstance(Map.of(), inputs, outputs);
        } catch (final ReflectiveOperationException failure) {
            throw new AssertionError("RecipeContext doesn't have the constructor of its ports", failure);
        }
    }

    /** Return a cell form whose filled cell differs from the filled cell of each other {@code itemDamage}. */
    private static CellForm cellForm(final int itemDamage, final int litresPerCell) {
        return new CellForm(
            new ItemStack(Items.potionitem, 1, itemDamage),
            new ItemStack(Items.glass_bottle),
            litresPerCell);
    }
}
