package dev.sculk.gui;

/** Colours of the click GUI (purple default plus four presets chosen in the Color Editor panel). */
public final class GuiPalette {
   public static final String[] NAMES = new String[]{"Sculk Purple", "Sculk Cyan", "Crimson Night", "Emerald Dark", "Royal Gold"};
   public static final int TEXT = 0xFFFFFFFF;
   public static final int INACTIVE_TEXT = 0xFFE6E6EE;
   public static final int SWITCH_ON = 0xFFBDFF00;
   public static final int SWITCH_OFF = 0xFFFF0000;

   public static int basic = 0x8C0E0B14;
   public static int outline = 0xFF673199;
   public static int fieldActive = 0x3356317F;
   public static int fieldInactive = 0x4056397F;
   public static int slider = 0xFF764899;
   public static int btnActive = 0xFF4E3366;
   public static int btnInactive = 0x783B2A4C;
   public static int scrollbar = 0x1EB376FD;
   public static int index;

   private GuiPalette() {
   }

   public static void apply(int idx) {
      index = idx;
      switch (idx) {
         case 1:
            set(0xE10E151C, 0x3800B4D8, 0x380077B6, 0x0E0077B6, 0xFF00B4D8, 0xFF005F88, 0x78182C3C, 0x2800E5FF);
            break;
         case 2:
            set(0xE1190E12, 0x38D90429, 0x389B0828, 0x0E9B0828, 0xFFE63946, 0xFF6E1423, 0x783A1821, 0x28FF4D6D);
            break;
         case 3:
            set(0xE10E1814, 0x382EC4B6, 0x381B7F6E, 0x0E1B7F6E, 0xFF2EC4B6, 0xFF1A5E53, 0x78193832, 0x2852B788);
            break;
         case 4:
            set(0xE118150E, 0x38E09F3E, 0x389E6B24, 0x0E9E6B24, 0xFFE09F3E, 0xFF6B4C1E, 0x78382B19, 0x28FFD166);
            break;
         default:
            index = 0;
            set(0xE1131019, 0x32673199, 0x3356317F, 0x0A56397F, 0xFF764899, 0xFF4E3366, 0x783B2A4C, 0x1EB376FD);
            break;
      }
   }

   private static void set(int b, int o, int fa, int fi, int s, int ba, int bi, int sb) {
      basic = 0x8C000000 | (b & 0xFFFFFF);
      fi = 0x40000000 | (fi & 0xFFFFFF);
      outline = 0xFF000000 | (o & 0xFFFFFF);
      fieldActive = fa;
      fieldInactive = fi;
      slider = s;
      btnActive = ba;
      btnInactive = bi;
      scrollbar = sb;
   }
}
