package dev.sculk.gui.ui;

import dev.sculk.SculkClient;
import dev.sculk.render.Fonts;
import dev.sculk.render.Gfx;
import dev.sculk.render.Toasts;
import dev.sculk.sound.Sounds;
import dev.sculk.util.ConfigManager;
import dev.sculk.util.Friends;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

/**
 * The two list tools of the GUI: friends and configs. Both are an input line with an add button on top and a scrolling
 * list below; the lists are refreshed twice a second instead of every frame.
 */
public abstract class ToolView {
   protected static final float ROW = 20.0F;
   protected final Field input;
   protected final ScrollArea scroll = new ScrollArea();
   private float vx;
   private float vy;
   private float vw;
   private float vh;
   private long refreshedAt;

   protected ToolView(int maxLength, String placeholder) {
      this.input = new Field(maxLength, this::submit);
      this.placeholder = placeholder;
   }

   private final String placeholder;

   protected abstract void submit();

   protected abstract void refresh();

   protected abstract float listHeight();

   /** Draws the list rows; (x, top) is the first row, rows are already scrolled. */
   protected abstract void drawList(float x, float top, float w, int mx, int my, boolean mouseOk);

   protected abstract boolean clickList(float x, float top, float w, int mx, int my, int button);

   protected abstract String addLabel();

   private void maybeRefresh() {
      long now = System.currentTimeMillis();
      if (now - this.refreshedAt > 500L) {
         this.refreshedAt = now;
         this.refresh();
      }
   }

   public void forceRefresh() {
      this.refreshedAt = 0L;
   }

   public void render(float x, float y, float w, float h, int mx, int my, boolean mouseOk) {
      this.vx = x;
      this.vy = y;
      this.vw = w;
      this.vh = h;
      this.maybeRefresh();

      float btnW = 44.0F;
      float fieldW = w - btnW - 6.0F;
      this.input.render(x, y, fieldW, 18.0F, this.placeholder, mouseOk && Ui.inside(mx, my, x, y, fieldW, 18.0));
      boolean overBtn = mouseOk && Ui.inside(mx, my, x + fieldW + 6.0F, y, btnW, 18.0);
      Gfx.rrect(x + fieldW + 6.0F, y, btnW, 18.0F, 2, overBtn ? Ui.accentA(0.30F) : Ui.accentA(0.18F));
      Gfx.border(x + fieldW + 6.0F, y, btnW, 18.0F, 2, Ui.accentA(0.6F));
      Gfx.textCentered(this.addLabel(), x + fieldW + 6.0F + btnW / 2.0F, Gfx.textY(y, 18.0F), Ui.TEXT, Fonts.MEDIUM);
      Gfx.flush();

      float listY = y + 26.0F;
      float listH = h - 26.0F;
      float content = this.listHeight();
      this.scroll.update(content, listH);
      Gfx.scissor(x - 2.0F, listY, x + w + 2.0F, listY + listH);
      try {
         this.drawList(x, listY - this.scroll.offset(), w - (this.scroll.overflows() ? 6.0F : 0.0F), mx, my, mouseOk && Ui.inside(mx, my, x, listY, w, listH));
         this.scroll.drawBar(x + w - 2.0F, listY, listH, listH, content);
         Gfx.flush();
      } finally {
         Gfx.endScissor();
      }
   }

   public boolean click(int mx, int my, int button) {
      float btnW = 44.0F;
      float fieldW = this.vw - btnW - 6.0F;
      if (Ui.inside(mx, my, this.vx, this.vy, fieldW, 18.0)) {
         this.input.focus();
         return true;
      } else if (Ui.inside(mx, my, this.vx + fieldW + 6.0F, this.vy, btnW, 18.0)) {
         this.submit();
         return true;
      }

      float listY = this.vy + 26.0F;
      float listH = this.vh - 26.0F;
      if (Ui.inside(mx, my, this.vx, listY, this.vw, listH)) {
         return this.clickList(this.vx, listY - this.scroll.offset(), this.vw - (this.scroll.overflows() ? 6.0F : 0.0F), mx, my, button);
      }

      return false;
   }

   public void wheel(double amount) {
      this.scroll.wheel(amount);
   }

   protected void rowBackground(float x, float y, float w, boolean hovered) {
      Gfx.rrect(x, y, w, ROW - 2.0F, 2, hovered ? Ui.CELL_HOVER : Ui.CELL);
   }

   // ==========================================================================================================

   public static final class Friend extends ToolView {
      private List<String> friends = new ArrayList<>();
      private List<String> online = new ArrayList<>();
      private List<String> addable = new ArrayList<>();

      public Friend() {
         super(16, "Player name");
      }

      @Override
      protected String addLabel() {
         return "Add";
      }

      @Override
      protected void submit() {
         if (Friends.add(this.input.value())) {
            Sounds.bool();
         }

         this.input.clear();
         this.forceRefresh();
      }

      @Override
      protected void refresh() {
         this.friends = Friends.names();
         List<String> names = new ArrayList<>();
         List<String> quick = new ArrayList<>();
         try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player != null && mc.getNetworkHandler() != null) {
               String self = mc.player.getName().getString();
               for (PlayerListEntry entry : mc.getNetworkHandler().getPlayerList()) {
                  String name = entry.getProfile().getName();
                  if (name != null && !name.equalsIgnoreCase(self) && Friends.isAddable(name) && !names.contains(name)) {
                     names.add(name);
                  }
               }

               names.sort(String.CASE_INSENSITIVE_ORDER);
               for (String name : names) {
                  if (!Friends.contains(name) && quick.size() < 16) {
                     quick.add(name);
                  }
               }
            }
         } catch (Throwable ignored) {
            // player list not available right now
         }

         this.online = names;
         this.addable = quick;
      }

      @Override
      protected float listHeight() {
         float h = (float)this.friends.size() * ROW;
         if (this.friends.isEmpty()) {
            h = ROW;
         }

         if (!this.addable.isEmpty()) {
            h += 22.0F + (float)this.addable.size() * ROW;
         }

         return h;
      }

      @Override
      protected void drawList(float x, float top, float w, int mx, int my, boolean ok) {
         float cursor = top;
         if (this.friends.isEmpty()) {
            Gfx.text("No friends yet", x + 2.0F, cursor + 6.0F, Ui.DIM, Fonts.MEDIUM);
            cursor += ROW;
         }

         for (String name : this.friends) {
            boolean hovered = ok && Ui.inside(mx, my, x, cursor, w, ROW - 2.0F);
            this.rowBackground(x, cursor, w, hovered);
            boolean here = false;
            for (String n : this.online) {
               if (n.equalsIgnoreCase(name)) {
                  here = true;
                  break;
               }
            }

            if (here) {
               Gfx.rect(x + 7.0F, cursor + 7.0F, 4.0F, 4.0F, Ui.GOOD);
            }

            Gfx.text(Fonts.fit(name, (int)w - 50, Fonts.MEDIUM), x + (here ? 16.0F : 8.0F), cursor + 5.0F, Ui.TEXT, Fonts.MEDIUM);
            Gfx.textRight("Remove", x + w - 8.0F, cursor + 5.0F, hovered ? Ui.BAD : Ui.DIM, Fonts.MEDIUM);
            if (hovered) {
               Ui.hint = "Click to remove " + name;
            }

            cursor += ROW;
         }

         if (!this.addable.isEmpty()) {
            Gfx.text("ON THIS SERVER", x + 2.0F, cursor + 8.0F, Ui.DIM, Fonts.SEMIBOLD);
            cursor += 22.0F;
            for (String name : this.addable) {
               boolean hovered = ok && Ui.inside(mx, my, x, cursor, w, ROW - 2.0F);
               this.rowBackground(x, cursor, w, hovered);
               Gfx.text(Fonts.fit(name, (int)w - 40, Fonts.MEDIUM), x + 8.0F, cursor + 5.0F, Ui.MUTED, Fonts.MEDIUM);
               Gfx.textRight("Add", x + w - 8.0F, cursor + 5.0F, hovered ? Ui.GOOD : Ui.DIM, Fonts.MEDIUM);
               cursor += ROW;
            }
         }
      }

      @Override
      protected boolean clickList(float x, float top, float w, int mx, int my, int button) {
         float cursor = top;
         if (this.friends.isEmpty()) {
            cursor += ROW;
         }

         for (String name : this.friends) {
            if (Ui.inside(mx, my, x, cursor, w, ROW - 2.0F)) {
               if (button == 0 || button == 1) {
                  Friends.remove(name);
                  Sounds.bool();
                  this.forceRefresh();
               }

               return true;
            }

            cursor += ROW;
         }

         if (!this.addable.isEmpty()) {
            cursor += 22.0F;
            for (String name : this.addable) {
               if (Ui.inside(mx, my, x, cursor, w, ROW - 2.0F)) {
                  if (button == 0) {
                     Friends.add(name);
                     Sounds.bool();
                     this.forceRefresh();
                  }

                  return true;
               }

               cursor += ROW;
            }
         }

         return false;
      }
   }

   // ==========================================================================================================

   public static final class Configs extends ToolView {
      private List<String> names = new ArrayList<>();

      public Configs() {
         super(24, "New config name");
      }

      @Override
      protected String addLabel() {
         return "Save";
      }

      @Override
      protected void submit() {
         try {
            String clean = ConfigManager.clean(this.input.value());
            if (ConfigManager.saveNamed(this.input.value(), SculkClient.modules())) {
               Toasts.show("Saved " + clean);
               Sounds.bool();
            }
         } catch (Throwable ignored) {
            // saving is best effort
         }

         this.input.clear();
         this.forceRefresh();
      }

      @Override
      protected void refresh() {
         try {
            this.names = ConfigManager.list();
         } catch (Throwable ignored) {
            this.names = new ArrayList<>();
         }
      }

      @Override
      protected float listHeight() {
         return Math.max(1, this.names.size()) * ROW;
      }

      @Override
      protected void drawList(float x, float top, float w, int mx, int my, boolean ok) {
         if (this.names.isEmpty()) {
            Gfx.text("No saved configs", x + 2.0F, top + 6.0F, Ui.DIM, Fonts.MEDIUM);
            return;
         }

         float cursor = top;
         for (String name : this.names) {
            boolean hovered = ok && Ui.inside(mx, my, x, cursor, w, ROW - 2.0F);
            this.rowBackground(x, cursor, w, hovered);
            Gfx.text(Fonts.fit(name, (int)w - 90, Fonts.MEDIUM), x + 8.0F, cursor + 5.0F, hovered ? Ui.TEXT : Ui.MUTED, Fonts.MEDIUM);
            if (hovered) {
               Gfx.textRight("Load  ·  RMB overwrite", x + w - 8.0F, cursor + 5.0F, Ui.DIM, Fonts.MEDIUM);
               Ui.hint = "Left click loads " + name + ", right click overwrites it with the current settings";
            }

            cursor += ROW;
         }
      }

      @Override
      protected boolean clickList(float x, float top, float w, int mx, int my, int button) {
         float cursor = top;
         for (String name : this.names) {
            if (Ui.inside(mx, my, x, cursor, w, ROW - 2.0F)) {
               try {
                  if (button == 0) {
                     ConfigManager.loadNamed(name, SculkClient.modules());
                     Toasts.show("Loaded " + name);
                  } else if (button == 1) {
                     ConfigManager.saveNamed(name, SculkClient.modules());
                     Toasts.show("Saved " + name);
                  }
               } catch (Throwable ignored) {
                  // config problems must not crash the GUI
               }

               Sounds.bool();
               return true;
            }

            cursor += ROW;
         }

         return false;
      }
   }
}
