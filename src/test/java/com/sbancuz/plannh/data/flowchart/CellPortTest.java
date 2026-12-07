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
import com.sbancuz.plannh.data.RecipeRoom;
import com.sbancuz.plannh.data.effect.EffectResult;
import com.sbancuz.plannh.data.provider.ProviderTestFixture;

import codechicken.lib.vec.Rectangle4i;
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

    @ParameterizedTest
    @MethodSource("seeds")
    void emptyCellsTakeAFreeSlotOfTheRecipeWhenOneExists(final long seed) {
        final Random random = new Random(seed);
        final RecipeContext context = buildCellLayout(random).withPicks(Map.of(), Map.of());
        final List<Rectangle4i> recipeSlots = new ArrayList<>();
        for (final Port<?> port : Stream.concat(
            context.inputs()
                .stream(),
            context.outputs()
                .stream())
            .toList()) {
            if (port instanceof CellPort cells && cells.isEmpty()) continue;
            for (final PositionedStack stack : port.getAllStacks()) recipeSlots.add(findSlot(stack));
        }

        final Rectangle4i area = new Rectangle4i(
            -random.nextInt(4),
            -random.nextInt(4),
            60 + random.nextInt(120),
            40 + random.nextInt(60));
        final List<Rectangle4i> backgroundSlots = new ArrayList<>();
        for (int i = random.nextInt(6); i > 0; i--) backgroundSlots.add(randomSlot(random, area));
        final List<Rectangle4i> blocked = new ArrayList<>();
        for (int i = random.nextInt(3); i > 0; i--) blocked.add(randomSlot(random, area));
        context.placeAddedPorts(new RecipeRoom(area, backgroundSlots, blocked));

        assertEmptyCellsPlaced(context, new RecipeRoom(area, backgroundSlots, blocked), recipeSlots);
    }

    @ParameterizedTest
    @MethodSource("roomSizes")
    void emptyCellsStayBelowARecipeWithoutRoom(final int areaWidth, final int areaHeight) {
        final FluidPort input = newFluidPort(1000, cellForm(1, 1000), 1, 1);
        final RecipeContext context = newContext(new ArrayList<>(List.of(input)), new ArrayList<>())
            .withPicks(Map.of(), Map.of());
        final List<Rectangle4i> recipeSlots = List.of(
            findSlot(
                input.getAllStacks()
                    .getFirst()));
        final RecipeRoom room = new RecipeRoom(new Rectangle4i(0, 0, areaWidth, areaHeight), List.of(), List.of());

        context.placeAddedPorts(room);

        assertEmptyCellsPlaced(context, room, recipeSlots);
    }

    private static Stream<Arguments> roomSizes() {
        return Stream.of(
            Arguments.of(18, 18),
            Arguments.of(35, 18),
            Arguments.of(36, 18),
            Arguments.of(18, 36),
            Arguments.of(36, 36));
    }

    /**
     * Assert that each port of empty cells is on a free slot of {@code room}, and on a free slot of
     * {@link RecipeRoom#slots} when one exists. When a port of empty cells is outside {@link RecipeRoom#area},
     * {@code assertEmptyCellsPlaced()} checks that {@code room} doesn't have a free slot. The port of empty inputs
     * takes a slot before the port of empty outputs.
     */
    private static void assertEmptyCellsPlaced(final RecipeContext context, final RecipeRoom room,
        final List<Rectangle4i> recipeSlots) {
        final List<Rectangle4i> taken = new ArrayList<>(room.blocked());
        taken.addAll(recipeSlots);
        for (final List<Port<?>> side : List.of(context.inputs(), context.outputs())) {
            if (!(!side.isEmpty() && side.getLast() instanceof CellPort cells && cells.isEmpty())) continue;
            final Rectangle4i slot = findSlot(
                side.getLast()
                    .getAllStacks()
                    .getFirst());

            final boolean hasFreeBackgroundSlot = room.slots()
                .stream()
                .anyMatch(candidate -> isFree(candidate, room.area(), taken));
            boolean hasFreeSlot = hasFreeBackgroundSlot;
            final Rectangle4i area = room.area();
            for (int y = area.y; y + 18 <= area.y + area.h; y++) {
                for (int x = area.x; x + 18 <= area.x + area.w; x++) {
                    hasFreeSlot |= isFree(new Rectangle4i(x, y, 18, 18), area, taken);
                }
            }

            assertEquals(hasFreeSlot, isFree(slot, area, taken));
            if (hasFreeBackgroundSlot) assertTrue(
                room.slots()
                    .stream()
                    .anyMatch(candidate -> candidate.x == slot.x && candidate.y == slot.y));
            taken.add(slot);
        }
    }

    private static boolean isFree(final Rectangle4i slot, final Rectangle4i area, final List<Rectangle4i> taken) {
        final boolean isInside = slot.x >= area.x && slot.y >= area.y
            && slot.x + slot.w <= area.x + area.w
            && slot.y + slot.h <= area.y + area.h;
        return isInside && taken.stream()
            .noneMatch(other -> other.intersects(slot));
    }

    private static Rectangle4i randomSlot(final Random random, final Rectangle4i area) {
        return new Rectangle4i(area.x + random.nextInt(area.w), area.y + random.nextInt(area.h), 18, 18);
    }

    /** Return the 18-pixel NEI slot of {@code stack}. The stack is 1 pixel inside the slot. */
    private static Rectangle4i findSlot(final PositionedStack stack) {
        return new Rectangle4i(stack.relx - 1, stack.rely - 1, 18, 18);
    }

    @ParameterizedTest
    @MethodSource("recipeTicksAndLitres")
    void craftTakesATickForEachCellAndKeepsItsEnergy(final int recipeTicks, final long litres) {
        final double energyPerT = 30;
        final FluidPort fluid = newFluidPort(litres, cellForm(0, 1000), 0, 0);
        final RecipeContext context = newContext(new ArrayList<>(List.of(fluid)), new ArrayList<>())
            .withPicks(Map.of(), Map.of());
        final MachineProfile profile = MachineProfile.builder("cells")
            .effect((cfg, ctx) -> new EffectResult(recipeTicks, energyPerT, 1))
            .build();

        final EffectResult effect = new MachineConfig(profile).computeEffect(context);

        final double cells = litres / 1000d;
        final int ticks = effect.durationTicks();
        assertTrue(ticks >= recipeTicks && ticks >= cells);
        assertTrue(ticks == recipeTicks || ticks < cells + 1);
        assertEquals(energyPerT * recipeTicks, effect.energyPerT() * ticks, energyPerT * recipeTicks * TOLERANCE);
    }

    private static Stream<Arguments> recipeTicksAndLitres() {
        final Random random = new Random(SEED);
        final Stream<Arguments> generated = IntStream.range(0, GENERATED_CASES)
            .mapToObj(_ -> Arguments.of(1 + random.nextInt(400), 1 + (long) random.nextInt(400_000)));
        final Stream<Arguments> boundaries = Stream.of(
            Arguments.of(16, 15_000L),
            Arguments.of(16, 16_000L),
            Arguments.of(16, 16_001L),
            Arguments.of(16, 17_000L),
            Arguments.of(1, 1L),
            Arguments.of(1, 1_001L));
        return Stream.concat(boundaries, generated);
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
