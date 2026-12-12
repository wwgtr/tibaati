# طباعتي

تطبيق أندرويد (8 فأحدث) للطباعة من الهاتف.

## الاتصال
Wi-Fi (بحث تلقائي أو IP)، USB بكابل OTG، بلوتوث، وخدمة الطباعة في أندرويد.

## لغات الطابعات
IPP (PDF وPWG وURF وJPEG وPCL)، ‏ESC/POS، ‏TSPL، ‏ZPL، ‏PCL 5.

## طابعات مستهدفة (لم تُجرّب على أجهزة حقيقية بعد)
| الطابعة | النوع |
|---|---|
| HP LaserJet M111w | Wi-Fi ‏(IPP) |
| HP DeskJet 2720 | Wi-Fi ‏(IPP) |
| Canon PIXMA G3420 | Wi-Fi ‏(IPP) |
| Epson EcoTank L3250 | Wi-Fi ‏(IPP) |
| Brother HL-L2350DW | Wi-Fi ‏(IPP) |
| Epson TM-T20III | إيصالات 80mm |
| Xprinter XP-58IIH | إيصالات 58mm |
| Xprinter XP-80C | إيصالات 80mm |
| Xprinter XP-420B | ملصقات TSPL |
| TSC TE200 | ملصقات TSPL |
| Zebra ZD220 | ملصقات ZPL |
| Zebra GK420d | ملصقات ZPL |

## حدود معروفة
- طابعات الليزر والحبر المنزلية عبر USB لا تعمل إلا إن كانت تفهم PCL. استخدم Wi-Fi.
- ملفات Word وExcel تُطبع بتنسيق مبسّط (نص وجداول). للتنسيق الأصلي احفظها PDF.
- لا يوجد مسح ضوئي ولا عرض لمستوى الحبر ولا اختيار درج الورق. الورق: A4 أو Letter.
- الطابعات التي تقبل IPPS المشفر فقط غير مدعومة.

## البناء
من تبويب Actions شغّل APK ثم نزّل `print-apk`. للاختبار: `sh test/run.sh`.

## المكتبات
[Liquid-Glass-Android](https://github.com/QWEA0/Liquid-Glass-Android) (رخصة MIT) للأزرار وشريط التبويبات.
