package com.sbancuz.plannh.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraft.event.ClickEvent;
import net.minecraft.event.HoverEvent;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraftforge.client.event.ClientChatReceivedEvent;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.gtnewhorizon.gtnhlib.chat.ItemHoverNbt;
import com.sbancuz.plannh.api.PlanAPI;
import com.sbancuz.plannh.data.flowchart.Graph;
import com.sbancuz.plannh.data.serialization.Serializer;

class ChatHandlerTest {

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void sharedPlanLinkImportsTheHoverItem(final boolean isHoverEncoded) {
        final NBTTagCompound plan = new NBTTagCompound();
        plan.setString(PlanAPI.PLANNH_DATA_KEY, Serializer.encodeGraph(new Graph()));
        final NBTTagCompound item = dirtItem();
        item.setTag("tag", plan);
        final String hoverText = isHoverEncoded ? ItemHoverNbt.format(item) : item.toString();
        final ClientChatReceivedEvent event = itemLink(hoverText);

        new ChatHandler().onClientChatReceived(event);

        assertEquals(
            "/plannh_import " + hoverText,
            event.message.getChatStyle()
                .getChatClickEvent()
                .getValue());
        assertNotNull(PlanAPI.importFromNBT(hoverText));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void ordinaryItemLinkIsUnchanged(final boolean isHoverEncoded) {
        final NBTTagCompound item = dirtItem();
        final ClientChatReceivedEvent event = itemLink(isHoverEncoded ? ItemHoverNbt.format(item) : item.toString());
        final IChatComponent original = event.message;

        new ChatHandler().onClientChatReceived(event);

        assertSame(original, event.message);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "x", "gtnhlib:nbt1:", "gtnhlib:nbt1:!" })
    void malformedHoverTextHasNoPlan(final String hoverText) {
        assertFalse(PlanAPI.containsPlanNHData(hoverText));
        assertNull(PlanAPI.importFromNBT(hoverText));
    }

    private static NBTTagCompound dirtItem() {
        final NBTTagCompound item = new NBTTagCompound();
        item.setShort("id", (short) 3);
        item.setByte("Count", (byte) 1);
        return item;
    }

    private static ClientChatReceivedEvent itemLink(final String nbt) {
        final IChatComponent item = new ChatComponentText("[Shared Item]");
        item.getChatStyle()
            .setChatClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nei_bookmark 1234abcd"))
            .setChatHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new ChatComponentText(nbt)));
        return new ClientChatReceivedEvent(
            new ChatComponentTranslation("nei.chat.item_link.text", new ChatComponentText("Developer"), item));
    }
}
