package dev.sculk.gui;

import dev.sculk.SculkClient;
import dev.sculk.gui.ui.Field;
import dev.sculk.gui.ui.Row;
import dev.sculk.gui.ui.ScrollArea;
import dev.sculk.gui.ui.ToolView;
import dev.sculk.gui.ui.Ui;
import dev.sculk.module.Category;
import dev.sculk.module.Module;
import dev.sculk.module.modules.client.Fps15;
import dev.sculk.module.setting.Setting;
import dev.sculk.render.Backdrop;
import dev.sculk.render.Fonts;
import dev.sculk.render.Gfx;
import dev.sculk.render.Toasts;
import dev.sculk.sound.Sounds;
import dev.sculk.util.ConfigManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * The sculk click GUI: one fixed window, categories on the left, module grid in the middle, settings of the selected
 * module on the right, character illustration behind. Left click toggles a module, right click opens its settings,
 * middle click binds it.
 */
public final class SculkGui extends Screen {
   private static final float TOP = 30.0F;
   private static final float FOOT = 18.0F;
   private static final float CELL_H = 22.0F;
   private static final float GAP = 4.0F;
   private static final String CREDIT = "Made By Hikmet";

   // ---- state that survives closing / resizing ---------------------------------------------------------------
   private static final List<Tab> TABS = new ArrayList<>();
   private static final Map<Module, Cell> CELLS = new HashMap<>();
   private static final Map<Module, List<Row>> ROWS = new HashMap<>();
   private static String tabId = "";
   private static Module selected;
   private static ToolView.Friend friends;
   private static ToolView.Configs configs;
   private static int maxNameWidth;
   private static int maxNameRevision = -1;

   private static final class Cell {
      final Module module;
      final String name;
      final String lname;
      final String ldesc;
      float on;
      float hover;
      boolean wasHover;
      int nameW;
      String bindText = "";
      int bindKey = -2;
      boolean bindHold;

      Cell(Module module) {
         this.module = module;
         this.name = module.getName();
         this.lname = this.name.toLowerCase(Locale.ROOT);
         String d = module.getDescription();
         this.ldesc = d == null ? "" : d.toLowerCase(Locale.ROOT);
         this.on = module.isEnabled() ? 1.0F : 0.0F;
      }
   }

   private static final class Tab {
      final String id;
      final String label;
      final int kind; // 0 modules, 1 friends, 2 configs
      final List<Cell> cells = new ArrayList<>();
      String count = "";
      float sel;
      float hover;
      float y;

      Tab(String id, String label, int kind) {
         this.id = id;
         this.label = label;
         this.kind = kind;
      }
   }

   private final class Bind implements Ui.Focusable {
      Module module;

      void begin(Module m) {
         this.module = m;
         Ui.setFocus(this);
      }

      @Override
      public boolean key(int code, int modifiers) {
         if (this.module != null) {
            this.module.key(code == 256 || code == 261 || code == 259 ? -1 : code);
         }

         this.module = null;
         Ui.focus = null;
         return true;
      }

      @Override
      public void chr(char c) {
      }

      @Override
      public void blur() {
         this.module = null;
      }
   }

   // ---- per instance -----------------------------------------------------------------------------------------
   private final Field search = new Field(32, () -> Ui.clearFocus());
   private final Bind bind = new Bind();
   private final ScrollArea gridScroll = new ScrollArea();
   private final ScrollArea paneScroll = new ScrollArea();
   private final List<Cell> results = new ArrayList<>();
   private Fps15 cfg;
   private float fade;
   private float paneFill;
   private boolean closing;
   private int failures;
   private long openedAt;
   private int searchVersion = -1;
   private String query = "";
   private String resultCount = "";
   private Module descFor;
   private int descWidth = -1;
   private int descRevision = -1;
   private List<String> descLines = new ArrayList<>();

   // layout of the last frame, shared by rendering and hit testing
   private float winX;
   private float winY;
   private float winW;
   private float winH;
   private float sideW;
   private float paneW;
   private float gridX;
   private float gridW;
   private float paneX;
   private float gridTop;
   private float gridBottom;
   private float cellX0;
   private float cellW;
   private float cellY0;
   private int cols = 1;
   private float searchX;
   private float searchW;
   private float toggleX;
   private float toggleY;
   private float bindTagX;
   private float bindTagW;
   private float holdX;
   private float holdW;
   private float toggleSegW;
   private float bindY;
   private float listTop;
   private float listBottom;

   public SculkGui() {
      super(Text.literal("sculk"));
      this.openedAt = System.currentTimeMillis();
      try {
         this.cfg = SculkClient.get(Fps15.class);
      } catch (Throwable ignored) {
         this.cfg = null;
      }

      ensureTabs();
   }

   // ==========================================================================================================
   // Data
   // ==========================================================================================================

   private static void ensureTabs() {
      if (!TABS.isEmpty()) {
         return;
      }

      for (Category category : Category.values()) {
         List<Module> modules = new ArrayList<>(SculkClient.byCategory(category));
         if (modules.isEmpty()) {
            continue;
         }

         modules.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
         Tab tab = new Tab(category.name(), category.label, 0);
         for (Module module : modules) {
            Cell cell = new Cell(module);
            CELLS.put(module, cell);
            tab.cells.add(cell);
         }

         tab.count = Integer.toString(tab.cells.size());
         TABS.add(tab);
      }

      TABS.add(new Tab("FRIENDS", "Friends", 1));
      TABS.add(new Tab("CONFIGS", "Configs", 2));
      friends = new ToolView.Friend();
      configs = new ToolView.Configs();
      if (tabId.isEmpty() && !TABS.isEmpty()) {
         tabId = TABS.get(0).id;
      }
   }

   private Tab activeTab() {
      for (Tab tab : TABS) {
         if (tab.id.equals(tabId)) {
            return tab;
         }
      }

      return TABS.isEmpty() ? null : TABS.get(0);
   }

   private List<Cell> visibleCells() {
      if (!this.query.isEmpty()) {
         return this.results;
      }

      Tab tab = this.activeTab();
      return tab == null || tab.kind != 0 ? this.results : tab.cells;
   }

   private void rebuildResults() {
      this.results.clear();
      if (this.query.isEmpty()) {
         return;
      }

      List<Cell> late = new ArrayList<>();
      for (Tab tab : TABS) {
         for (Cell cell : tab.cells) {
            if (cell.lname.startsWith(this.query)) {
               this.results.add(cell);
            } else if (cell.lname.contains(this.query) || cell.ldesc.contains(this.query)) {
               late.add(cell);
            }
         }
      }

      this.results.addAll(late);
      this.resultCount = Integer.toString(this.results.size());
   }

   private static List<Row> rowsFor(Module module) {
      List<Row> list = ROWS.get(module);
      if (list == null) {
         list = new ArrayList<>();
         try {
            for (Setting<?> setting : module.settings()) {
               try {
                  Row row = Row.create(setting);
                  if (row != null) {
                     list.add(row);
                  }
               } catch (Throwable ignored) {
                  // one broken setting must not hide the others
               }
            }
         } catch (Throwable ignored) {
            // module without a usable settings list
         }

         ROWS.put(module, list);
      }

      return list;
   }

   private static void measureNames() {
      if (maxNameRevision == Fonts.revision()) {
         return;
      }

      maxNameRevision = Fonts.revision();
      int max = 40;
      for (Tab tab : TABS) {
         for (Cell cell : tab.cells) {
            cell.nameW = Fonts.width(cell.name, Fonts.MEDIUM);
            max = Math.max(max, cell.nameW);
         }
      }

      maxNameWidth = max;
   }

   // ==========================================================================================================
   // Screen plumbing
   // ==========================================================================================================

   @Override
   protected void init() {
      Ui.clearFocus();
   }

   @Override
   public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
   }

   @Override
   public boolean shouldPause() {
      return false;
   }

   @Override
   public void close() {
      this.requestClose();
   }

   private void requestClose() {
      if (this.closing) {
         return;
      }

      this.closing = true;
      Ui.clearFocus();
      Sounds.swipeOut();
      if (this.cfg != null && !this.cfg.animations()) {
         this.fade = 0.0F;
      }
   }

   private void finishClose() {
      try {
         if (this.cfg != null && this.cfg.isEnabled()) {
            this.cfg.setEnabled(false);
            if (MinecraftClient.getInstance().currentScreen == this) {
               MinecraftClient.getInstance().setScreen(null);
            }
         } else {
            MinecraftClient.getInstance().setScreen(null);
         }
      } catch (Throwable error) {
         MinecraftClient.getInstance().setScreen(null);
      }
   }

   @Override
   public void removed() {
      Ui.clearFocus();
      try {
         ConfigManager.save(SculkClient.modules());
      } catch (Throwable ignored) {
         // saving is best effort
      }

      if (this.cfg != null) {
         this.cfg.onScreenClosed();
      }
   }

   // ==========================================================================================================
   // Layout
   // ==========================================================================================================

   private void layout() {
      this.winW = Ui.clamp((float)this.width - 24.0F, 330.0F, 640.0F);
      this.winW = Math.min(this.winW, (float)this.width - 4.0F);
      this.winH = Math.min(Ui.clamp((float)this.height - 24.0F, 210.0F, 372.0F), (float)this.height - 4.0F);
      this.winX = Math.round(((float)this.width - this.winW) / 2.0F);
      this.winY = Math.round(((float)this.height - this.winH) / 2.0F + (1.0F - this.fade) * 6.0F);
      this.sideW = this.winW < 480.0F ? 88.0F : 108.0F;
      this.paneW = Ui.clamp(this.winW * 0.37F, 150.0F, 238.0F);
      this.gridX = this.winX + this.sideW;
      this.gridW = this.winW - this.sideW - this.paneW;
      this.paneX = this.winX + this.winW - this.paneW;
      this.gridTop = this.winY + TOP;
      this.gridBottom = this.winY + this.winH - FOOT;
   }

   // ==========================================================================================================
   // Rendering
   // ==========================================================================================================

   @Override
   public void render(DrawContext context, int mouseX, int mouseY, float delta) {
      Ui.frame();
      boolean animate = this.cfg == null || this.cfg.animations();
      this.fade = animate ? Ui.approach(this.fade, this.closing ? 0.0F : 1.0F, 15.0F) : (this.closing ? 0.0F : 1.0F);
      if (this.closing && this.fade <= 0.02F) {
         this.finishClose();
         return;
      }

      try {
         Fonts.housekeeping();
         if (this.cfg != null) {
            Ui.accent = this.cfg.accent();
         }

         Gfx.begin(context);
         Gfx.alpha = this.fade;
         this.draw(context, mouseX, mouseY);
         this.failures = 0;
      } catch (Throwable error) {
         Gfx.reset();
         this.failures++;
         if (this.failures == 1) {
            org.slf4j.LoggerFactory.getLogger("sculk").error("ClickGUI render error", error);
         }

         if (this.failures >= 4) {
            Toasts.show("GUI error, closed");
            this.finishClose();
         }
      } finally {
         Gfx.alpha = 1.0F;
      }

      try {
         Toasts.render(context);
      } catch (Throwable ignored) {
         // toast problems are cosmetic
      }
   }

   private void draw(DrawContext context, int mx, int my) {
      this.layout();
      measureNames();
      int mouseX = mx;
      int mouseY = my;
      boolean live = !this.closing;
      Tab tab = this.activeTab();
      if (tab == null) {
         return;
      }

      // search text -> filtered list
      if (this.searchVersion != this.search.version()) {
         this.searchVersion = this.search.version();
         this.query = this.search.value().toLowerCase(Locale.ROOT);
         this.rebuildResults();
         this.gridScroll.reset();
      }

      float dim = this.cfg == null ? 0.42F : this.cfg.dim();
      Gfx.rect(0.0F, 0.0F, (float)this.width, (float)this.height, Gfx.alphaOf(0xFF000000, dim));
      Gfx.rrect(this.winX, this.winY, this.winW, this.winH, 4, Ui.WINDOW);
      this.drawSidebar(mouseX, mouseY, live);
      Gfx.border(this.winX, this.winY, this.winW, this.winH, 4, Ui.LINE_STRONG);
      Gfx.flush();

      // illustration, inside the window right of the sidebar
      boolean art = this.cfg == null || this.cfg.background();
      if (art) {
         float opacity = this.cfg == null ? 0.6F : this.cfg.imageOpacity();
         Backdrop.draw(context, this.gridX, this.winY + 1.0F, this.winW - this.sideW - 1.0F, this.winH - 2.0F, opacity);
      }

      this.drawTopBar(mouseX, mouseY, tab, live);
      Gfx.flush();
      this.drawContent(mouseX, mouseY, tab, live);
      this.drawFooter();
      Gfx.flush();
      this.drawPane(mouseX, mouseY, live);
   }

   private void drawSidebar(int mx, int my, boolean live) {
      Gfx.rrect(this.winX, this.winY, this.sideW, this.winH, 4, Ui.SIDEBAR);
      Gfx.rect(this.winX + this.sideW - 6.0F, this.winY, 6.0F, this.winH, Ui.SIDEBAR);
      Gfx.rect(this.winX + this.sideW - 1.0F, this.winY + 1.0F, 1.0F, this.winH - 2.0F, Ui.LINE);

      // wordmark
      Gfx.rect(this.winX + 12.0F, this.winY + 15.0F, 4.0F, 4.0F, Ui.accent);
      Gfx.text("sculk", this.winX + 22.0F, this.winY + 12.0F, Ui.TEXT, Fonts.SEMIBOLD);
      Gfx.text("v" + SculkClient.VERSION, this.winX + 12.0F, this.winY + 25.0F, Ui.DIM, Fonts.REGULAR);
      Gfx.rect(this.winX + 12.0F, this.winY + 40.0F, this.sideW - 24.0F, 1.0F, Ui.LINE);

      float y = this.winY + 48.0F;
      boolean toolsDrawn = false;
      for (Tab tab : TABS) {
         if (tab.kind != 0 && !toolsDrawn) {
            toolsDrawn = true;
            y += 4.0F;
            Gfx.text("TOOLS", this.winX + 14.0F, y + 2.0F, Ui.DIM, Fonts.SEMIBOLD);
            y += 14.0F;
         }

         tab.y = y;
         boolean active = tab.id.equals(tabId) && this.query.isEmpty();
         boolean hovered = live && Ui.inside(mx, my, this.winX + 4.0F, y, this.sideW - 9.0F, 20.0);
         tab.sel = Ui.approach(tab.sel, active ? 1.0F : 0.0F, 16.0F);
         tab.hover = Ui.approach(tab.hover, hovered ? 1.0F : 0.0F, 20.0F);
         float bx = this.winX + 4.0F;
         float bw = this.sideW - 9.0F;
         if (tab.hover > 0.02F || tab.sel > 0.02F) {
            Gfx.rrect(bx, y, bw, 20.0F, 2, Gfx.mix(Gfx.alphaOf(Ui.CELL, tab.hover), Ui.accentA(0.12F), tab.sel));
         }

         if (tab.sel > 0.02F) {
            Gfx.rect(bx, y + 4.0F, 2.0F, 12.0F, Ui.accentA(tab.sel));
         }

         int color = Gfx.mix(Ui.MUTED, Ui.TEXT, Math.max(tab.sel, tab.hover * 0.7F));
         Gfx.text(tab.label, this.winX + 14.0F, y + 6.0F, color, tab.sel > 0.5F ? Fonts.SEMIBOLD : Fonts.MEDIUM);
         if (!tab.count.isEmpty()) {
            Gfx.textRight(tab.count, this.winX + this.sideW - 12.0F, y + 6.0F, Ui.DIM, Fonts.REGULAR);
         }

         y += 20.0F;
      }

      String credit = Fonts.fit(CREDIT, (int)this.sideW - 16, Fonts.REGULAR);
      Gfx.textCentered(credit, this.winX + this.sideW / 2.0F, this.winY + this.winH - 15.0F, Ui.DIM, Fonts.REGULAR);
   }

   private void drawTopBar(int mx, int my, Tab tab, boolean live) {
      float x = this.gridX;
      Gfx.rect(x, this.winY + TOP - 1.0F, this.gridW, 1.0F, Ui.LINE);
      boolean searching = !this.query.isEmpty();
      String title = searching ? "Search" : tab.label;
      String count = searching ? this.resultCount : tab.count;
      Gfx.text(title, x + 14.0F, Gfx.textY(this.winY, TOP - 1.0F), Ui.TEXT, Fonts.SEMIBOLD);
      if (!count.isEmpty()) {
         Gfx.text(count, x + 20.0F + (float)Fonts.width(title, Fonts.SEMIBOLD), Gfx.textY(this.winY, TOP - 1.0F), Ui.DIM, Fonts.REGULAR);
      }

      float titleEnd = x + 28.0F + (float)Fonts.width(title, Fonts.SEMIBOLD) + (float)Fonts.width(count, Fonts.REGULAR);
      this.searchW = Math.min(150.0F, this.gridX + this.gridW - 10.0F - titleEnd);
      this.searchW = Math.max(this.searchW, 70.0F);
      this.searchX = this.gridX + this.gridW - 10.0F - this.searchW;
      float sy = this.winY + 6.0F;
      this.search.render(this.searchX, sy, this.searchW, 18.0F, "Search", live && Ui.inside(mx, my, this.searchX, sy, this.searchW, 18.0));
   }

   private void drawContent(int mx, int my, Tab tab, boolean live) {
      float pad = this.gridW < 170.0F ? 6.0F : 10.0F;
      boolean mouseIn = live && Ui.inside(mx, my, this.gridX, this.gridTop, this.gridW, this.gridBottom - this.gridTop);
      if (tab.kind != 0 && this.query.isEmpty()) {
         ToolView view = tab.kind == 1 ? friends : configs;
         view.render(this.gridX + pad, this.gridTop + 8.0F, this.gridW - pad * 2.0F, this.gridBottom - this.gridTop - 12.0F, mx, my, mouseIn);
         return;
      }

      List<Cell> list = this.visibleCells();
      float areaW = this.gridW - pad * 2.0F;
      float minCell = (float)maxNameWidth + 24.0F;
      this.cols = Math.max(1, Math.min(4, (int)((areaW + GAP) / (minCell + GAP))));
      this.cellW = (areaW - GAP * (float)(this.cols - 1)) / (float)this.cols;
      this.cellX0 = this.gridX + pad;
      int rows = (list.size() + this.cols - 1) / this.cols;
      float content = 8.0F + (float)rows * (CELL_H + GAP) + 6.0F;
      float view = this.gridBottom - this.gridTop;
      this.gridScroll.update(content, view);
      this.cellY0 = this.gridTop + 8.0F - this.gridScroll.offset();

      if (list.isEmpty()) {
         Gfx.textCentered("No modules found", this.gridX + this.gridW / 2.0F, this.gridTop + 40.0F, Ui.DIM, Fonts.MEDIUM);
         return;
      }

      Gfx.scissor(this.gridX, this.gridTop, this.gridX + this.gridW, this.gridBottom);
      try {
         for (int i = 0; i < list.size(); i++) {
            Cell cell = list.get(i);
            float cx = this.cellX0 + (float)(i % this.cols) * (this.cellW + GAP);
            float cy = this.cellY0 + (float)(i / this.cols) * (CELL_H + GAP);
            if (cy + CELL_H < this.gridTop || cy > this.gridBottom) {
               continue;
            }

            this.drawCell(cell, cx, cy, mx, my, mouseIn);
         }

         this.gridScroll.drawBar(this.gridX + this.gridW - 4.0F, this.gridTop + 4.0F, view - 8.0F, view, content);
         Gfx.flush();
      } finally {
         Gfx.endScissor();
      }
   }

   private void drawCell(Cell cell, float cx, float cy, int mx, int my, boolean mouseIn) {
      Module module = cell.module;
      boolean hovered = mouseIn && Ui.inside(mx, my, cx, cy, this.cellW, CELL_H);
      if (hovered) {
         if (!cell.wasHover) {
            Sounds.scroll();
         }

         String description = module.getDescription();
         if (description != null) {
            Ui.hint = description;
         }
      }

      cell.wasHover = hovered;
      cell.on = Ui.approach(cell.on, module.isEnabled() ? 1.0F : 0.0F, 14.0F);
      cell.hover = Ui.approach(cell.hover, hovered ? 1.0F : 0.0F, 22.0F);
      Gfx.rrect(cx, cy, this.cellW, CELL_H, 2, Gfx.mix(Ui.CELL, Ui.CELL_HOVER, cell.hover));
      if (cell.on > 0.01F) {
         Gfx.rrect(cx, cy, this.cellW, CELL_H, 2, Ui.accentA(0.14F * cell.on));
         Gfx.rect(cx, cy + 3.0F, 2.0F, CELL_H - 6.0F, Ui.accentA(cell.on));
      }

      if (module == selected) {
         Gfx.border(cx, cy, this.cellW, CELL_H, 2, Ui.accentA(0.65F));
      }

      float ty = Gfx.textY(cy, CELL_H);
      int nameColor = Gfx.mix(Ui.MUTED, Ui.TEXT, Math.max(cell.on, cell.hover * 0.75F));
      String shown = cell.nameW + 16 > (int)this.cellW ? Fonts.fit(cell.name, (int)this.cellW - 16, Fonts.MEDIUM) : cell.name;
      Gfx.text(shown, cx + 9.0F, ty, nameColor, Fonts.MEDIUM);

      int key = module.getKey();
      boolean hold = module.isHoldBind();
      if (key != cell.bindKey || hold != cell.bindHold) {
         cell.bindKey = key;
         cell.bindHold = hold;
         cell.bindText = key < 0 ? "" : (hold ? Ui.keyName(key) + "*" : Ui.keyName(key));
      }

      if (!cell.bindText.isEmpty()) {
         int bw = Fonts.width(cell.bindText, Fonts.REGULAR);
         if (cell.nameW + 9 + bw + 14 <= (int)this.cellW) {
            Gfx.textRight(cell.bindText, cx + this.cellW - 7.0F, ty, Ui.DIM, Fonts.REGULAR);
         }
      }
   }

   private void drawFooter() {
      float y = this.gridBottom;
      Gfx.rect(this.gridX, y, this.gridW, 1.0F, Ui.LINE);
      boolean show = this.cfg == null || this.cfg.descriptions();
      String text = show && !Ui.hint.isEmpty() ? Ui.hint : "LMB toggle  ·  RMB settings  ·  MMB bind";
      int color = show && !Ui.hint.isEmpty() ? Ui.MUTED : Ui.DIM;
      Gfx.text(Fonts.fit(text, (int)this.gridW - 28, Fonts.REGULAR), this.gridX + 14.0F, Gfx.textY(y + 1.0F, FOOT - 1.0F), color, Fonts.REGULAR);
   }

   // ---- settings pane ----------------------------------------------------------------------------------------

   private void drawPane(int mx, int my, boolean live) {
      boolean has = selected != null;
      this.paneFill = Ui.approach(this.paneFill, has ? 1.0F : 0.0F, 14.0F);
      float px = this.paneX;
      float right = this.winX + this.winW - 1.0F;
      if (this.paneFill > 0.01F) {
         Gfx.rect(px, this.winY + 1.0F, right - px, this.winH - 2.0F, Gfx.alphaOf(0xE00B0C11, this.paneFill));
      }

      Gfx.rect(px, this.winY + 1.0F, 1.0F, this.winH - 2.0F, Ui.LINE);
      if (!has) {
         float cx = px + this.paneW / 2.0F;
         Gfx.textCentered("No module selected", cx, this.winY + 16.0F, Ui.MUTED, Fonts.SEMIBOLD);
         Gfx.textCentered("Right click a module", cx, this.winY + 29.0F, Ui.DIM, Fonts.REGULAR);
         Gfx.textCentered("to edit its settings", cx, this.winY + 39.0F, Ui.DIM, Fonts.REGULAR);
         this.listTop = 0.0F;
         this.listBottom = 0.0F;
         Gfx.flush();
         return;
      }

      Module module = selected;
      Cell cell = CELLS.get(module);
      float x = px + 12.0F;
      float w = this.paneW - 24.0F;
      float y = this.winY + 12.0F;
      Gfx.text(module.getCategory().label.toUpperCase(Locale.ROOT), x, y, Ui.DIM, Fonts.SEMIBOLD);
      Gfx.text(Fonts.fit(module.getName(), (int)w - 36, Fonts.SEMIBOLD), x, y + 11.0F, Ui.TEXT, Fonts.SEMIBOLD);
      this.toggleX = x + w - 26.0F;
      this.toggleY = y + 11.0F;
      Row.drawSwitch(this.toggleX, this.toggleY, 26.0F, 12.0F, cell == null ? (module.isEnabled() ? 1.0F : 0.0F) : cell.on);

      if (this.descFor != module || this.descWidth != (int)w || this.descRevision != Fonts.revision()) {
         this.descFor = module;
         this.descWidth = (int)w;
         this.descRevision = Fonts.revision();
         String d = module.getDescription();
         this.descLines = Fonts.wrap(d == null ? "" : d, (int)w, Fonts.REGULAR);
         if (this.descLines.size() > 3) {
            List<String> cut = new ArrayList<>(this.descLines.subList(0, 3));
            cut.set(2, Fonts.fit(cut.get(2) + " " + this.descLines.get(3), (int)w, Fonts.REGULAR));
            this.descLines = cut;
         }
      }

      float dy = y + 27.0F;
      for (String line : this.descLines) {
         Gfx.text(line, x, dy, Ui.MUTED, Fonts.REGULAR);
         dy += 10.0F;
      }

      float ruleY = dy + 4.0F;
      Gfx.rect(x, ruleY, w, 1.0F, Ui.LINE);

      // bind row
      this.bindY = ruleY + 6.0F;
      Gfx.text("Bind", x, this.bindY + 6.0F, Ui.MUTED, Fonts.MEDIUM);
      this.toggleSegW = (float)Fonts.width("Toggle", Fonts.MEDIUM) + 10.0F;
      float holdSegW = (float)Fonts.width("Hold", Fonts.MEDIUM) + 10.0F;
      this.holdW = holdSegW;
      float segX = x + w - this.toggleSegW - holdSegW - 2.0F;
      boolean hold = module.isHoldBind();
      Gfx.rrect(segX, this.bindY + 3.0F, this.toggleSegW, 14.0F, 2, hold ? Ui.CELL : Ui.accentA(0.22F));
      Gfx.rrect(segX + this.toggleSegW + 2.0F, this.bindY + 3.0F, holdSegW, 14.0F, 2, hold ? Ui.accentA(0.22F) : Ui.CELL);
      Gfx.textCentered("Toggle", segX + this.toggleSegW / 2.0F, this.bindY + 6.0F, hold ? Ui.MUTED : Ui.TEXT, Fonts.MEDIUM);
      Gfx.textCentered("Hold", segX + this.toggleSegW + 2.0F + holdSegW / 2.0F, this.bindY + 6.0F, hold ? Ui.TEXT : Ui.MUTED, Fonts.MEDIUM);
      this.holdX = segX + this.toggleSegW + 2.0F;
      boolean listening = this.bind.module == module;
      String keyText = listening ? "Press a key" : Ui.keyName(module.getKey());
      this.bindTagW = (float)Fonts.width(keyText, Fonts.MEDIUM) + 12.0F;
      this.bindTagX = segX - 6.0F - this.bindTagW;
      Gfx.rrect(this.bindTagX, this.bindY + 3.0F, this.bindTagW, 14.0F, 2, listening ? Ui.accentA(0.16F) : Ui.FIELD);
      Gfx.border(this.bindTagX, this.bindY + 3.0F, this.bindTagW, 14.0F, 2, listening ? Ui.accentA(0.8F) : Ui.LINE);
      Gfx.textCentered(keyText, this.bindTagX + this.bindTagW / 2.0F, this.bindY + 6.0F, listening ? Ui.accent : Ui.TEXT, Fonts.MEDIUM);
      Gfx.rect(x, this.bindY + 21.0F, w, 1.0F, Ui.LINE);
      Gfx.flush();

      // settings list
      this.listTop = this.bindY + 23.0F;
      this.listBottom = this.winY + this.winH - 6.0F;
      List<Row> rows = rowsFor(module);
      float total = 4.0F;
      for (Row row : rows) {
         if (row.visible()) {
            total += row.height() + 4.0F;
         }
      }

      float view = this.listBottom - this.listTop;
      this.paneScroll.update(total, view);
      float rw = w - (this.paneScroll.overflows() ? 6.0F : 0.0F);
      boolean ok = live && Ui.inside(mx, my, px, this.listTop, this.paneW, view);
      float cursor = this.listTop + 4.0F - this.paneScroll.offset();
      Gfx.scissor(px + 1.0F, this.listTop, right, this.listBottom);
      try {
         for (Row row : rows) {
            if (!row.visible()) {
               row.placed = false;
               continue;
            }

            float h = row.height();
            if (cursor + h >= this.listTop && cursor <= this.listBottom) {
               row.place(x, cursor, rw);
               row.render(mx, my, ok);
            } else {
               row.placed = false;
            }

            cursor += h + 4.0F;
         }

         this.paneScroll.drawBar(right - 4.0F, this.listTop + 2.0F, view - 4.0F, view, total);
         Gfx.flush();
      } finally {
         Gfx.endScissor();
      }
   }

   // ==========================================================================================================
   // Input
   // ==========================================================================================================

   private void selectTab(Tab tab) {
      if (!tab.id.equals(tabId) || !this.query.isEmpty()) {
         tabId = tab.id;
         this.search.clear();
         this.gridScroll.reset();
         Sounds.swipeIn();
      }
   }

   private void selectModule(Module module) {
      if (selected == module) {
         selected = null;
         Sounds.swipeOut();
      } else {
         selected = module;
         this.paneScroll.reset();
         Sounds.swipeIn();
      }
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      if (this.closing) {
         return true;
      }

      try {
         int mx = (int)mouseX;
         int my = (int)mouseY;
         Ui.clearFocus();
         if (!Ui.inside(mx, my, this.winX, this.winY, this.winW, this.winH)) {
            return true;
         }

         if (Ui.inside(mx, my, this.searchX, this.winY + 6.0F, this.searchW, 18.0)) {
            this.search.focus();
            return true;
         }

         for (Tab tab : TABS) {
            if (button == 0 && Ui.inside(mx, my, this.winX + 4.0F, tab.y, this.sideW - 9.0F, 20.0) && tab.y > 0.0F) {
               this.selectTab(tab);
               return true;
            }
         }

         if (Ui.inside(mx, my, this.gridX, this.gridTop, this.gridW, this.gridBottom - this.gridTop)) {
            Tab tab = this.activeTab();
            if (tab != null && tab.kind != 0 && this.query.isEmpty()) {
               return (tab.kind == 1 ? friends : configs).click(mx, my, button) || true;
            }

            List<Cell> list = this.visibleCells();
            for (int i = 0; i < list.size(); i++) {
               float cx = this.cellX0 + (float)(i % this.cols) * (this.cellW + GAP);
               float cy = this.cellY0 + (float)(i / this.cols) * (CELL_H + GAP);
               if (Ui.inside(mx, my, cx, cy, this.cellW, CELL_H)) {
                  Module module = list.get(i).module;
                  if (button == 0) {
                     module.toggle();
                  } else if (button == 1) {
                     this.selectModule(module);
                  } else if (button == 2) {
                     selected = module;
                     this.bind.begin(module);
                  }

                  return true;
               }
            }

            return true;
         }

         if (selected != null && mx >= this.paneX) {
            this.paneClick(mx, my, button);
            return true;
         }
      } catch (Throwable error) {
         org.slf4j.LoggerFactory.getLogger("sculk").error("ClickGUI click error", error);
      }

      return true;
   }

   private void paneClick(int mx, int my, int button) {
      Module module = selected;
      if (module == null || button != 0 && button != 1) {
         return;
      }

      if (button == 0 && Ui.inside(mx, my, this.toggleX - 4.0F, this.toggleY - 2.0F, 34.0, 16.0)) {
         module.toggle();
         return;
      }

      if (button == 0 && Ui.inside(mx, my, this.bindTagX, this.bindY + 3.0F, this.bindTagW, 14.0)) {
         this.bind.begin(module);
         return;
      }

      float segX = this.holdX - 2.0F - this.toggleSegW;
      if (button == 0 && Ui.inside(mx, my, segX, this.bindY + 3.0F, this.toggleSegW, 14.0)) {
         module.setHoldBind(false);
         Sounds.bool();
         return;
      }

      if (button == 0 && Ui.inside(mx, my, this.holdX, this.bindY + 3.0F, this.holdW, 14.0)) {
         module.setHoldBind(true);
         Sounds.bool();
         return;
      }

      if (my >= this.listTop && my <= this.listBottom) {
         for (Row row : rowsFor(module)) {
            if (row.placed && row.visible() && row.click(mx, my, button)) {
               return;
            }
         }
      }
   }

   @Override
   public boolean mouseReleased(double mouseX, double mouseY, int button) {
      try {
         if (selected != null) {
            for (Row row : rowsFor(selected)) {
               row.release();
            }
         }
      } catch (Throwable ignored) {
         // nothing to release
      }

      return true;
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (this.closing) {
         return true;
      }

      try {
         if (selected != null && mouseX >= this.paneX && mouseY >= this.listTop && mouseY <= this.listBottom) {
            this.paneScroll.wheel(verticalAmount);
         } else if (Ui.inside(mouseX, mouseY, this.gridX, this.gridTop, this.gridW, this.gridBottom - this.gridTop)) {
            Tab tab = this.activeTab();
            if (tab != null && tab.kind != 0 && this.query.isEmpty()) {
               (tab.kind == 1 ? friends : configs).wheel(verticalAmount);
            } else {
               this.gridScroll.wheel(verticalAmount);
            }
         }
      } catch (Throwable ignored) {
         // scrolling is cosmetic
      }

      return true;
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      if (this.closing) {
         return true;
      }

      try {
         if (Ui.focus != null && Ui.focus.key(keyCode, modifiers)) {
            return true;
         }

         if (keyCode == 70 && (modifiers & 2) != 0) {
            this.search.focus();
            return true;
         }

         if (keyCode == 298) {
            Fonts.cycleMode();
            return true;
         }

         if (keyCode == 256) {
            if (!this.query.isEmpty()) {
               this.search.clear();
            } else {
               this.requestClose();
            }

            return true;
         }
      } catch (Throwable error) {
         org.slf4j.LoggerFactory.getLogger("sculk").error("ClickGUI key error", error);
         return true;
      }

      return super.keyPressed(keyCode, scanCode, modifiers);
   }

   @Override
   public boolean charTyped(char chr, int modifiers) {
      if (this.closing) {
         return true;
      }

      try {
         if (Ui.focus != null) {
            Ui.focus.chr(chr);
            return true;
         }

         // typing anywhere starts a search, except for the character of the key that opened the GUI
         if (System.currentTimeMillis() - this.openedAt > 250L && chr > ' ' && !Character.isISOControl(chr)) {
            this.search.focus();
            this.search.chr(chr);
            return true;
         }
      } catch (Throwable ignored) {
         // ignore broken input
      }

      return true;
   }
}
