"""Test için ÖRNEK (uydurma) çizim ve PV Elite tarzı hesap raporu PDF'leri üretir.
Gerçek proje belgesi değildir; yalnız programın denenmesi içindir."""
import os
import sys

from reportlab.lib.pagesizes import A3, A4, landscape
from reportlab.pdfgen import canvas


def tablo(c, x, y, sutunlar, satirlar, yuk=14, fs=7):
    xs = [x]
    for _, w in sutunlar:
        xs.append(xs[-1] + w)
    c.setFont("Helvetica-Bold", fs)
    for (b, _), x0 in zip(sutunlar, xs):
        c.drawString(x0 + 3, y - yuk + 4, b)
    c.setFont("Helvetica", fs)
    for i, r in enumerate(satirlar, start=1):
        for v, x0 in zip(r, xs):
            c.drawString(x0 + 3, y - yuk * (i + 1) + 4, str(v))
    for i in range(len(satirlar) + 2):
        c.line(xs[0], y - yuk * i, xs[-1], y - yuk * i)
    for x0 in xs:
        c.line(x0, y, x0, y - yuk * (len(satirlar) + 1))


def cizim(yol, no, rev, sayfa_turu):
    c = canvas.Canvas(yol, pagesize=landscape(A3))
    W, H = landscape(A3)
    c.rect(20, 20, W - 40, H - 40)
    if sayfa_turu == "genel":
        c.setFont("Helvetica-Bold", 9)
        c.drawString(40, H - 50, "DESIGN DATA")
        tablo(c, 40, H - 55, [("ITEM", 200), ("VALUE", 160)], [
            ("DESIGN CODE", "ASME SEC. VIII DIV.1 2025 EDITION"),
            ("DESIGN PRESSURE (INTERNAL)", "0.60 MPa"),
            ("DESIGN PRESSURE (EXTERNAL)", "FULL VACUUM"),
            ("MAWP (HOT & CORRODED)", "0.628 MPa"),
            ("DESIGN TEMPERATURE", "240 °C"),
            ("MDMT", "-18 °C @ 0.628 MPa"),
            ("HYDROSTATIC TEST PRESSURE", "0.988 MPa"),
            ("TEST POSITION", "HORIZONTAL"),
            ("CORROSION ALLOWANCE", "3 mm"),
            ("RADIOGRAPHY", "FULL (RT-1)"),
            ("JOINT EFFICIENCY", "1.0"),
            ("PWHT", "NOT REQUIRED"),
            ("INSIDE DIAMETER", "1260 mm"),
            ("T/T LENGTH", "3050 mm"),
            ("IMPACT TEST", "NOT REQUIRED (UCS-66)"),
            ("ORIENTATION", "VERTICAL"),
            ("SHELL COURSES", "2 COURSES"),
        ])
        c.setFont("Helvetica-Bold", 9)
        c.drawString(450, H - 50, "NOZZLE SCHEDULE")
        tablo(c, 450, H - 55, [("MARK", 40), ("QTY", 30), ("SIZE", 45), ("RATING", 50), ("FACING", 40),
                               ("TYPE", 40), ("SCH/THK", 55), ("SERVICE", 90), ("DETAIL", 70)], [
            ("N1", 1, "DN50", "CL.600", "RF", "LWN", "16.6 mm", "INLET", "UW-16.1(d)"),
            ("N2", 1, "DN50", "CL.600", "RF", "LWN", "16.6 mm", "OUTLET", "UW-16.1(d)"),
            ("N3", 1, "DN100", "CL.600", "RF", "WN", "SCH 80", "DRAIN", "UW-16.1(d)"),
            ("N4", 1, "DN80", "CL.600", "RF", "WN", "SCH 80", "PSV", "UW-16.1(d)"),
            ("N5", 1, "DN80", "CL.600", "RF", "WN", "SCH 80", "SPARE", "UW-16.1(d)"),
            ("N6", 1, "DN50", "CL.600", "RF", "LWN", "16.6 mm", "LEVEL", "UW-16.1(d)"),
            ("V", 1, "DN50", "CL.300", "RF", "LWN", "16.6 mm", "VENT", "UW-16.1(d)"),
            ("K1", 1, "DN80", "CL.300", "RF", "WN", "SCH 80", "LEVEL GAUGE", "UW-16.1(d)"),
            ("K2", 1, "DN80", "CL.300", "RF", "WN", "SCH 80", "LEVEL GAUGE", "UW-16.1(d)"),
            ("K3", 1, "DN50", "CL.300", "RF", "LWN", "16.6 mm", "PI", "UW-16.1(d)"),
            ("K4", 1, "DN50", "CL.300", "RF", "LWN", "16.6 mm", "TI", "UW-16.1(d)"),
            ("K5", 1, "DN50", "CL.300", "RF", "LWN", "16.6 mm", "PT", "UW-16.1(d)"),
            ("M", 1, "590 mm", "CL.150", "RF", "WN", "10 mm", "MANHOLE", "UW-16.1(d)"),
        ])
        c.setFont("Helvetica-Bold", 9)
        c.drawString(450, H - 300, "BILL OF MATERIALS")
        tablo(c, 450, H - 305, [("NO", 25), ("DESCRIPTION", 190), ("MATERIAL", 110), ("DIMENSION", 140)], [
            (1, "SHELL", "SA-516 Gr.70", "t=10 mm ID1260x3050"),
            (2, "TOP HEAD 2:1 S.E.", "SA-516 Gr.70", "t=10 mm (MIN. 8 mm)"),
            (3, "BOTTOM HEAD 2:1 S.E.", "SA-516 Gr.70", "t=10 mm (MIN. 8 mm)"),
            (4, "NOZZLE NECK N3, N4, N5, K1, K2", "SA-106 Gr.B", "SCH 80"),
            (5, "LWN FLANGE N1, N2, N6, V, K3, K4, K5", "SA-105N", "LWN"),
            (6, "WN FLANGE N3, N4, N5, K1, K2, M", "SA-105N", "WN RF"),
            (7, "REPAD N1, N2, N3", "SA-516 Gr.70", "t=10 mm"),
            (8, "MANHOLE NECK M", "SA-516 Gr.70", "t=10 mm"),
            (9, "REPAD M", "SA-516 Gr.70", "t=10 mm"),
            (10, "BLIND FLANGE M 24\" CL.150", "SA-105N", "24\" CL.150"),
            (11, "STUD BOLT M 20 PCS 1 1/4\" x 190 mm", "SA-193 Gr.B7", "1 1/4\"-7UNC"),
            (12, "HEAVY HEX NUT M 40 PCS", "SA-194 Gr.2H", "1 1/4\"-7UNC"),
            (13, "SUPPORT LEGS 3 PCS", "SA-516 Gr.70", "3 LEGS WELDED TO SHELL"),
        ])
        c.setFont("Helvetica", 8)
        c.drawString(40, H - 360, "HEADS: HOT FORMED, NORMALIZED 900 °C 30 MIN.")
        c.drawString(40, H - 372, "LIFTING LUGS: 2 PCS")
    else:
        c.setFont("Helvetica", 10)
        c.drawString(60, H - 80, f"DETAIL DRAWING ({sayfa_turu.upper()})")
    # antet
    c.setFont("Helvetica", 7)
    x0, y0 = W - 380, 30
    c.rect(x0, y0, 360, 90)
    c.drawString(x0 + 5, y0 + 75, "CLIENT: ORNEK RAFINERI A.S.")
    c.drawString(x0 + 5, y0 + 62, "PLANT LOCATION: Ornek Mah. Deneme Cad. No:1 Kocaeli")
    c.drawString(x0 + 5, y0 + 49, "TITLE: VERTICAL TANK")
    c.drawString(x0 + 5, y0 + 36, f"DWG NO: {no}")
    c.drawString(x0 + 250, y0 + 36, f"REV: {rev}")
    c.drawString(x0 + 5, y0 + 23, "SERIAL NO: 4671-01-01")
    c.drawString(x0 + 5, y0 + 10, "SAMPLE MANUFACTURER (ORNEK - NOT A REAL DRAWING)")
    c.save()


def hesap(yol):
    c = canvas.Canvas(yol, pagesize=A4)
    W, H = A4
    sayfalar = [
        ["PV Elite 2024 (SAMPLE REPORT - NOT REAL)", "", "Vessel Design Summary", "",
         "Design Code: ASME Code Section VIII Division 1, 2025", "",
         "Diameter Spec : 1260.000 mm ID",
         "Vessel Design Length, Tangent to Tangent      3050.00 mm", "",
         "Internal Design Temperature                   240 C",
         "Internal Design Pressure                      0.600 MPa",
         "External Design Temperature                   240 C",
         "External Design Pressure                      0.103 MPa", "",
         "Maximum Allowable Working Pressure            0.628 MPa",
         "External Max. Allowable Working Pressure      0.155 MPa",
         "Hydrostatic Test Pressure                     0.988 MPa", "",
         "Total Vessel Volume                           4.360 m3", "",
         "Required Minimum Design Metal Temperature     -18.0 C",
         "Warmest Computed Minimum Design Metal Temperature  -29.0 C", "",
         "Wind Design Code                              ASCE-7 2022",
         "Earthquake Design Code                        ASCE-7 2022"],
        ["Hydrostatic Test Pressure Results:", "",
         "Pressure per UG99b       = 1.3 * M.A.W.P. * Sa/S        0.988 MPa",
         "Lowest Stress Ratio (LSR)                               1.210", "",
         "MDMT Summary:", "The vessel is exempt from impact testing per UCS-66(a) Curve B.",
         "Impact testing is not required.", "",
         "Nozzle Calculations per WRC 537", "Lifting Lug Calculations", "",
         "Wind Load Calculation", "Exposure Category : B", "Risk Category : II",
         "Basic Wind Speed [V] : 35.6 m/s", "", "Leg Calculations per AISC 9th Edition"],
    ]
    for satirlar in sayfalar:
        c.setFont("Courier", 9)
        y = H - 50
        for s in satirlar:
            c.drawString(40, y, s)
            y -= 13
        c.showPage()
    c.save()


if __name__ == "__main__":
    k = sys.argv[1] if len(sys.argv) > 1 else "ornekler"
    os.makedirs(k, exist_ok=True)
    cizim(os.path.join(k, "DHB-4671-01-01-1100-R4.pdf"), "DHB-4671-01-01-1100", "4", "genel")
    cizim(os.path.join(k, "DHB-4671-01-01-1200-R2.pdf"), "DHB-4671-01-01-1200", "2", "nozzle details")
    hesap(os.path.join(k, "4671-01-01_Hesap_Raporu.pdf"))
