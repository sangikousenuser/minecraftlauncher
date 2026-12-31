package jp.taro.terminalhelper;

import com.tom.storagemod.gui.AbstractStorageTerminalScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import jp.taro.terminalhelper.mixin.JeiOverlayAccess;
import jp.taro.terminalhelper.mixin.TerminalSearchAccess;
import mezz.jei.common.Internal;
import mezz.jei.common.util.ImmutableRect2i;
import mezz.jei.gui.input.GuiTextFieldFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** A small arrow at the end of the search fields of the terminals and of JEI; a click shows the last searches. */
public final class HistoryList {
    /** The width that the arrow takes from the field. */
    public static final int ARROW = 10;
    private static final int ROW = 12;
    private static final int WIDEST = 200;
    private static final int ESCAPE = 256;

    private static SearchHistory open;
    private static Screen openOn;
    private static boolean swallowRelease;
    private static int mouseX;
    private static int mouseY;

    private HistoryList() {
    }

    /** A search field on the screen: its frame, and how to put a text into it. */
    private record Field(SearchHistory history, EditBox box, int x, int y, int width, int height, Consumer<String> set) {
        boolean onArrow(double px, double py) {
            return px >= x + width - ARROW && px < x + width && py >= y && py < y + height;
        }
    }

    private record Area(int x, int y, int width, int height) {
        boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    private static List<Field> fields(Screen screen) {
        List<Field> all = new ArrayList<>(2);
        if (screen instanceof AbstractStorageTerminalScreen<?>) {
            EditBox box = ((TerminalSearchAccess) screen).terminalhelper$searchField();
            if (box != null) {
                all.add(new Field(SearchHistory.TERMINAL, box, box.m_252754_() - 2, box.m_252907_() - 2,
                        box.m_5711_() + ARROW + 2, box.m_93694_() + 3, box::m_94144_));
            }
        }
        Internal.getOptionalJeiRuntime().ifPresent(jei -> {
            if (jei.getIngredientListOverlay() instanceof JeiOverlayAccess overlay && overlay.terminalhelper$isSearchDisplayed()
                    && jei.getIngredientListOverlay().isListDisplayed()) {
                GuiTextFieldFilter box = overlay.terminalhelper$searchField();
                ImmutableRect2i area = box.getArea();
                if (area.getWidth() > 3 * ARROW) {
                    all.add(new Field(SearchHistory.JEI, box, area.getX(), area.getY(), area.getWidth(), area.getHeight(),
                            jei.getIngredientFilter()::setFilterText));
                }
            }
        });
        return all;
    }

    private static Field opened(Screen screen) {
        if (open != null && openOn == screen) {
            for (Field field : fields(screen)) {
                if (field.history == open) {
                    return field;
                }
            }
        }
        open = null;
        openOn = null;
        return null;
    }

    private static Area area(Screen screen, Field field) {
        Font font = Minecraft.m_91087_().f_91062_;
        int width = field.width;
        if (field.history.entries().isEmpty()) {
            width = Math.max(width, font.m_92852_(Component.m_237115_("terminalhelper.no_searches")) + 8);
        }
        for (String entry : field.history.entries()) {
            width = Math.max(width, Math.min(WIDEST, font.m_92895_(entry) + 8));
        }
        int height = Math.max(1, field.history.entries().size()) * ROW + 2;
        int x = Math.max(0, Math.min(field.x, screen.f_96543_ - width));
        int below = field.y + field.height;
        return new Area(x, below + height <= screen.f_96544_ ? below : field.y - height, width, height);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDraw(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        GuiGraphics graphics = event.getGuiGraphics();
        mouseX = event.getMouseX();
        mouseY = event.getMouseY();
        Field opened = opened(screen);
        for (Field field : fields(screen)) {
            graphics.m_280168_().m_85836_();
            graphics.m_280168_().m_252880_(0, 0, 200);
            arrow(graphics, field, opened != null && opened.history == field.history);
            graphics.m_280168_().m_85849_();
        }
        if (opened != null) {
            graphics.m_280168_().m_85836_();
            graphics.m_280168_().m_252880_(0, 0, 500);
            list(graphics, opened, area(screen, opened));
            graphics.m_280168_().m_85849_();
        }
    }

    private static void arrow(GuiGraphics graphics, Field field, boolean up) {
        int color = field.onArrow(mouseX, mouseY) ? 0xFFFFE060 : 0xFFFFFFFF;
        int x = field.x + field.width - ARROW + 2;
        int y = field.y + field.height / 2 - 1;
        for (int line = 0; line < 3; line++) {
            int row = up ? y + 2 - line : y + line;
            graphics.m_280509_(x + line, row, x + 5 - line, row + 1, color);
        }
    }

    private static void list(GuiGraphics graphics, Field field, Area area) {
        Font font = Minecraft.m_91087_().f_91062_;
        graphics.m_280509_(area.x, area.y, area.x + area.width, area.y + area.height, 0xFFA0A0A0);
        graphics.m_280509_(area.x + 1, area.y + 1, area.x + area.width - 1, area.y + area.height - 1, 0xFF101010);
        List<String> entries = field.history.entries();
        if (entries.isEmpty()) {
            graphics.m_280430_(font, Component.m_237115_("terminalhelper.no_searches"), area.x + 4, area.y + 3, 0x808080);
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            int y = area.y + 1 + i * ROW;
            boolean under = area.contains(mouseX, mouseY) && row(area, mouseY) == i;
            if (under) {
                graphics.m_280509_(area.x + 1, y, area.x + area.width - 1, y + ROW, 0xFF405878);
            }
            graphics.m_280488_(font, font.m_92834_(entries.get(i), area.width - 8), area.x + 4, y + 2, under ? 0xFFFFFF : 0xD0D0D0);
        }
    }

    private static int row(Area area, double y) {
        return (int) Math.floor((y - area.y - 1) / ROW);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        double x = event.getMouseX();
        double y = event.getMouseY();
        swallowRelease = false;
        Field opened = opened(screen);
        if (opened != null) {
            Area area = area(screen, opened);
            if (area.contains(x, y)) {
                int row = row(area, y);
                if (row >= 0 && row < opened.history.entries().size()) {
                    String entry = opened.history.entries().get(row);
                    opened.set.accept(entry);
                    opened.history.chosen(entry);
                    close();
                }
                swallow(event);
                return;
            }
        }
        for (Field field : fields(screen)) {
            if (field.onArrow(x, y)) {
                boolean wasOpen = opened != null && opened.history == field.history;
                open = wasOpen ? null : field.history;
                openOn = wasOpen ? null : screen;
                swallow(event);
                return;
            }
        }
        close();
    }

    private static void swallow(ScreenEvent.MouseButtonPressed.Pre event) {
        swallowRelease = true;
        event.setCanceled(true);
    }

    private static void close() {
        open = null;
        openOn = null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRelease(ScreenEvent.MouseButtonReleased.Pre event) {
        if (swallowRelease) {
            swallowRelease = false;
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onScroll(ScreenEvent.MouseScrolled.Pre event) {
        Field opened = opened(event.getScreen());
        if (opened != null && area(event.getScreen(), opened).contains(event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onKey(ScreenEvent.KeyPressed.Pre event) {
        if (opened(event.getScreen()) != null) {
            close();
            if (event.getKeyCode() == ESCAPE) {
                event.setCanceled(true);
            }
        }
    }

    /** What lies under the list must not cover it with its description. */
    @SubscribeEvent
    public static void onTooltip(RenderTooltipEvent.Pre event) {
        Screen screen = Minecraft.m_91087_().f_91080_;
        if (open == null || screen == null) {
            return;
        }
        Field opened = opened(screen);
        if (opened != null && area(screen, opened).contains(mouseX, mouseY)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        Screen screen = Minecraft.m_91087_().f_91080_;
        if (event.phase != TickEvent.Phase.END || screen == null) {
            return;
        }
        for (Field field : fields(screen)) {
            String text = field.box.m_94155_();
            field.history.watch(text, field.box.m_93696_());
            if (field.history == SearchHistory.TERMINAL) {
                SearchHistory.terminalText(text);
            }
        }
    }

    @SubscribeEvent
    public static void onClose(ScreenEvent.Closing event) {
        for (Field field : fields(event.getScreen())) {
            String text = field.box.m_94155_();
            if (field.history == SearchHistory.TERMINAL) {
                SearchHistory.terminalText(text);
            }
            field.history.closed(text);
        }
        close();
    }

    /** A terminal has set up its search field: make room for the arrow and search for the same as before. */
    public static boolean onTerminalField(EditBox box) {
        box.m_93674_(box.m_5711_() - ARROW);
        String before = SearchHistory.terminalText();
        if (before == null) {
            return false;
        }
        box.m_94144_(before);
        return true;
    }
}
