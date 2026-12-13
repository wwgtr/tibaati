package com.saif.print.core;

/** Common printers and how each is usually reached. What a printer itself reports wins. */
public final class Presets {
    public static final class Model {
        public final String name, language, note;
        public final int dpi, dots, labelW, labelH;
        /** 0: the language's usual port. */
        public final int port;

        Model(String name, String language, int dpi, int dots, int labelW, int labelH, String note) {
            this(name, language, dpi, dots, labelW, labelH, note, 0);
        }

        Model(String name, String language, int dpi, int dots, int labelW, int labelH, String note, int port) {
            this.port = port;
            this.name = name;
            this.language = language;
            this.dpi = dpi;
            this.dots = dots;
            this.labelW = labelW;
            this.labelH = labelH;
            this.note = note;
        }
    }

    public static final Model[] ALL = {
        new Model("HP LaserJet M111w", "IPP", 600, 0, 0, 0, "Wi-Fi"),
        new Model("HP DeskJet 2720", "IPP", 300, 0, 0, 0, "Wi-Fi"),
        new Model("Canon PIXMA G3420", "IPP", 300, 0, 0, 0, "Wi-Fi"),
        new Model("Epson EcoTank L3250", "IPP", 300, 0, 0, 0, "Wi-Fi"),
        new Model("Brother HL-L2350DW", "IPP", 300, 0, 0, 0, "Wi-Fi"),
        new Model("Epson TM-T20III (80mm)", "ESCPOS", 203, 576, 0, 0, "USB أو شبكة"),
        new Model("Xprinter XP-58IIH (58mm)", "ESCPOS", 203, 384, 0, 0, "USB أو بلوتوث"),
        new Model("Xprinter XP-80C (80mm)", "ESCPOS", 203, 576, 0, 0, "USB أو شبكة"),
        new Model("Xprinter XP-420B", "TSPL", 203, 832, 100, 150, "ملصقات USB"),
        new Model("TSC TE200", "TSPL", 203, 832, 50, 30, "ملصقات USB"),
        new Model("Zebra ZD220", "ZPL", 203, 832, 100, 150, "ملصقات USB"),
        new Model("Zebra GK420d", "ZPL", 203, 832, 100, 150, "ملصقات USB أو شبكة"),
        new Model("Brother DCP / MFC / HL", "IPP", 600, 0, 0, 0, "Wi-Fi · AirPrint و Mopria"),
        new Model("Samsung / Xerox / Dell", "IPP", 600, 0, 0, 0, "Wi-Fi · ليزر"),
        new Model("Lexmark / Ricoh / Kyocera", "IPP", 600, 0, 0, 0, "Wi-Fi · مكتبية"),
        new Model("Konica Minolta / Sharp / Toshiba", "IPP", 600, 0, 0, 0, "Wi-Fi · مكتبية"),
        new Model("OKI / Kodak", "IPP", 600, 0, 0, 0, "Wi-Fi"),
        new Model("مكتبية تقبل PDF مباشرة", "PDF", 600, 0, 0, 0, "شبكة 9100 · Ricoh وKyocera وXerox وغيرها"),
        new Model("مشتركة من كمبيوتر أو راوتر", "PCL", 300, 0, 0, 0, "LPD منفذ 515", 515),
        new Model("طابعة PCL 5 عامة (ليزر)", "PCL", 300, 0, 0, 0, "USB أو شبكة 9100"),
    };

    private Presets() { }
}
