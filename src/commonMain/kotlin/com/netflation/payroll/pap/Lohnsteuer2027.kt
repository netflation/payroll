// NOT A BMF PROGRAM. Netflation's build of the BMF's draft Programmablaufplan (PAP) for 2027, dated 8 October 2026, which
// the BMF published as a PDF only and has since withdrawn: the BMF's program for 2026 with the changes the draft states,
// translated mechanically into Kotlin. It runs only for the 2027 preview; by the BMF's letter of 4 December 2026,
// employers calculate the wage tax from January 2027 with the programs for 2026 until the BMF announces those for 2027.
// Not covered by the MPL notice of this repository: see the README, "The BMF's program".
// GENERATED from the XML of that build. DO NOT EDIT.
// Source: Netflation's draft build, sha256 abd40b42da9ea270691cf7f1b72c4a33d23ffc6d2a042c379b23e1ef80fda1bd
@file:Suppress("ktlint", "FunctionName", "PropertyName", "LocalVariableName", "VariableNaming", "ConstructorParameterNaming")

package com.netflation.payroll.pap

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapProgram
import com.netflation.payroll.PapRound

class Lohnsteuer2027 : PapProgram {
    private companion object {
        val L_0_4: BigDecimal = PapMath.bd("0.4")
        val L_0_384: BigDecimal = PapMath.bd("0.384")
        val L_0_368: BigDecimal = PapMath.bd("0.368")
        val L_0_352: BigDecimal = PapMath.bd("0.352")
        val L_0_336: BigDecimal = PapMath.bd("0.336")
        val L_0_32: BigDecimal = PapMath.bd("0.32")
        val L_0_304: BigDecimal = PapMath.bd("0.304")
        val L_0_288: BigDecimal = PapMath.bd("0.288")
        val L_0_272: BigDecimal = PapMath.bd("0.272")
        val L_0_256: BigDecimal = PapMath.bd("0.256")
        val L_0_24: BigDecimal = PapMath.bd("0.24")
        val L_0_224: BigDecimal = PapMath.bd("0.224")
        val L_0_208: BigDecimal = PapMath.bd("0.208")
        val L_0_192: BigDecimal = PapMath.bd("0.192")
        val L_0_176: BigDecimal = PapMath.bd("0.176")
        val L_0_16: BigDecimal = PapMath.bd("0.16")
        val L_0_152: BigDecimal = PapMath.bd("0.152")
        val L_0_144: BigDecimal = PapMath.bd("0.144")
        val L_0_14: BigDecimal = PapMath.bd("0.14")
        val L_0_136: BigDecimal = PapMath.bd("0.136")
        val L_0_132: BigDecimal = PapMath.bd("0.132")
        val L_0_128: BigDecimal = PapMath.bd("0.128")
        val L_0_124: BigDecimal = PapMath.bd("0.124")
        val L_0_12: BigDecimal = PapMath.bd("0.12")
        val L_0_116: BigDecimal = PapMath.bd("0.116")
        val L_0_112: BigDecimal = PapMath.bd("0.112")
        val L_0_108: BigDecimal = PapMath.bd("0.108")
        val L_0_104: BigDecimal = PapMath.bd("0.104")
        val L_0_1: BigDecimal = PapMath.bd("0.1")
        val L_0_096: BigDecimal = PapMath.bd("0.096")
        val L_0_092: BigDecimal = PapMath.bd("0.092")
        val L_0_088: BigDecimal = PapMath.bd("0.088")
        val L_0_084: BigDecimal = PapMath.bd("0.084")
        val L_0_08: BigDecimal = PapMath.bd("0.08")
        val L_0_076: BigDecimal = PapMath.bd("0.076")
        val L_0_072: BigDecimal = PapMath.bd("0.072")
        val L_0_068: BigDecimal = PapMath.bd("0.068")
        val L_0_064: BigDecimal = PapMath.bd("0.064")
        val L_0_06: BigDecimal = PapMath.bd("0.06")
        val L_0_056: BigDecimal = PapMath.bd("0.056")
        val L_0_052: BigDecimal = PapMath.bd("0.052")
        val L_0_048: BigDecimal = PapMath.bd("0.048")
        val L_0_044: BigDecimal = PapMath.bd("0.044")
        val L_0_04: BigDecimal = PapMath.bd("0.04")
        val L_0_036: BigDecimal = PapMath.bd("0.036")
        val L_0_032: BigDecimal = PapMath.bd("0.032")
        val L_0_028: BigDecimal = PapMath.bd("0.028")
        val L_0_024: BigDecimal = PapMath.bd("0.024")
        val L_0_02: BigDecimal = PapMath.bd("0.02")
        val L_0_016: BigDecimal = PapMath.bd("0.016")
        val L_0_012: BigDecimal = PapMath.bd("0.012")
        val L_0_008: BigDecimal = PapMath.bd("0.008")
        val L_0_004: BigDecimal = PapMath.bd("0.004")
        val L_0: BigDecimal = PapMath.bd("0")
        val L_3000: BigDecimal = PapMath.bd("3000")
        val L_2880: BigDecimal = PapMath.bd("2880")
        val L_2760: BigDecimal = PapMath.bd("2760")
        val L_2640: BigDecimal = PapMath.bd("2640")
        val L_2520: BigDecimal = PapMath.bd("2520")
        val L_2400: BigDecimal = PapMath.bd("2400")
        val L_2280: BigDecimal = PapMath.bd("2280")
        val L_2160: BigDecimal = PapMath.bd("2160")
        val L_2040: BigDecimal = PapMath.bd("2040")
        val L_1920: BigDecimal = PapMath.bd("1920")
        val L_1800: BigDecimal = PapMath.bd("1800")
        val L_1680: BigDecimal = PapMath.bd("1680")
        val L_1560: BigDecimal = PapMath.bd("1560")
        val L_1440: BigDecimal = PapMath.bd("1440")
        val L_1320: BigDecimal = PapMath.bd("1320")
        val L_1200: BigDecimal = PapMath.bd("1200")
        val L_1140: BigDecimal = PapMath.bd("1140")
        val L_1080: BigDecimal = PapMath.bd("1080")
        val L_1050: BigDecimal = PapMath.bd("1050")
        val L_1020: BigDecimal = PapMath.bd("1020")
        val L_990: BigDecimal = PapMath.bd("990")
        val L_960: BigDecimal = PapMath.bd("960")
        val L_930: BigDecimal = PapMath.bd("930")
        val L_900: BigDecimal = PapMath.bd("900")
        val L_870: BigDecimal = PapMath.bd("870")
        val L_840: BigDecimal = PapMath.bd("840")
        val L_810: BigDecimal = PapMath.bd("810")
        val L_780: BigDecimal = PapMath.bd("780")
        val L_750: BigDecimal = PapMath.bd("750")
        val L_720: BigDecimal = PapMath.bd("720")
        val L_690: BigDecimal = PapMath.bd("690")
        val L_660: BigDecimal = PapMath.bd("660")
        val L_630: BigDecimal = PapMath.bd("630")
        val L_600: BigDecimal = PapMath.bd("600")
        val L_570: BigDecimal = PapMath.bd("570")
        val L_540: BigDecimal = PapMath.bd("540")
        val L_510: BigDecimal = PapMath.bd("510")
        val L_480: BigDecimal = PapMath.bd("480")
        val L_450: BigDecimal = PapMath.bd("450")
        val L_420: BigDecimal = PapMath.bd("420")
        val L_390: BigDecimal = PapMath.bd("390")
        val L_360: BigDecimal = PapMath.bd("360")
        val L_330: BigDecimal = PapMath.bd("330")
        val L_300: BigDecimal = PapMath.bd("300")
        val L_270: BigDecimal = PapMath.bd("270")
        val L_240: BigDecimal = PapMath.bd("240")
        val L_210: BigDecimal = PapMath.bd("210")
        val L_180: BigDecimal = PapMath.bd("180")
        val L_150: BigDecimal = PapMath.bd("150")
        val L_120: BigDecimal = PapMath.bd("120")
        val L_90: BigDecimal = PapMath.bd("90")
        val L_60: BigDecimal = PapMath.bd("60")
        val L_30: BigDecimal = PapMath.bd("30")
        val L_864: BigDecimal = PapMath.bd("864")
        val L_828: BigDecimal = PapMath.bd("828")
        val L_792: BigDecimal = PapMath.bd("792")
        val L_756: BigDecimal = PapMath.bd("756")
        val L_684: BigDecimal = PapMath.bd("684")
        val L_648: BigDecimal = PapMath.bd("648")
        val L_612: BigDecimal = PapMath.bd("612")
        val L_576: BigDecimal = PapMath.bd("576")
        val L_504: BigDecimal = PapMath.bd("504")
        val L_468: BigDecimal = PapMath.bd("468")
        val L_432: BigDecimal = PapMath.bd("432")
        val L_396: BigDecimal = PapMath.bd("396")
        val L_342: BigDecimal = PapMath.bd("342")
        val L_324: BigDecimal = PapMath.bd("324")
        val L_315: BigDecimal = PapMath.bd("315")
        val L_306: BigDecimal = PapMath.bd("306")
        val L_297: BigDecimal = PapMath.bd("297")
        val L_288: BigDecimal = PapMath.bd("288")
        val L_279: BigDecimal = PapMath.bd("279")
        val L_261: BigDecimal = PapMath.bd("261")
        val L_252: BigDecimal = PapMath.bd("252")
        val L_243: BigDecimal = PapMath.bd("243")
        val L_234: BigDecimal = PapMath.bd("234")
        val L_225: BigDecimal = PapMath.bd("225")
        val L_216: BigDecimal = PapMath.bd("216")
        val L_207: BigDecimal = PapMath.bd("207")
        val L_198: BigDecimal = PapMath.bd("198")
        val L_189: BigDecimal = PapMath.bd("189")
        val L_171: BigDecimal = PapMath.bd("171")
        val L_162: BigDecimal = PapMath.bd("162")
        val L_153: BigDecimal = PapMath.bd("153")
        val L_144: BigDecimal = PapMath.bd("144")
        val L_135: BigDecimal = PapMath.bd("135")
        val L_126: BigDecimal = PapMath.bd("126")
        val L_117: BigDecimal = PapMath.bd("117")
        val L_108: BigDecimal = PapMath.bd("108")
        val L_99: BigDecimal = PapMath.bd("99")
        val L_81: BigDecimal = PapMath.bd("81")
        val L_72: BigDecimal = PapMath.bd("72")
        val L_63: BigDecimal = PapMath.bd("63")
        val L_54: BigDecimal = PapMath.bd("54")
        val L_45: BigDecimal = PapMath.bd("45")
        val L_36: BigDecimal = PapMath.bd("36")
        val L_27: BigDecimal = PapMath.bd("27")
        val L_18: BigDecimal = PapMath.bd("18")
        val L_9: BigDecimal = PapMath.bd("9")
        val L_1900: BigDecimal = PapMath.bd("1900")
        val L_1824: BigDecimal = PapMath.bd("1824")
        val L_1748: BigDecimal = PapMath.bd("1748")
        val L_1672: BigDecimal = PapMath.bd("1672")
        val L_1596: BigDecimal = PapMath.bd("1596")
        val L_1520: BigDecimal = PapMath.bd("1520")
        val L_1444: BigDecimal = PapMath.bd("1444")
        val L_1368: BigDecimal = PapMath.bd("1368")
        val L_1292: BigDecimal = PapMath.bd("1292")
        val L_1216: BigDecimal = PapMath.bd("1216")
        val L_1064: BigDecimal = PapMath.bd("1064")
        val L_988: BigDecimal = PapMath.bd("988")
        val L_912: BigDecimal = PapMath.bd("912")
        val L_836: BigDecimal = PapMath.bd("836")
        val L_760: BigDecimal = PapMath.bd("760")
        val L_722: BigDecimal = PapMath.bd("722")
        val L_665: BigDecimal = PapMath.bd("665")
        val L_646: BigDecimal = PapMath.bd("646")
        val L_627: BigDecimal = PapMath.bd("627")
        val L_608: BigDecimal = PapMath.bd("608")
        val L_589: BigDecimal = PapMath.bd("589")
        val L_551: BigDecimal = PapMath.bd("551")
        val L_532: BigDecimal = PapMath.bd("532")
        val L_513: BigDecimal = PapMath.bd("513")
        val L_494: BigDecimal = PapMath.bd("494")
        val L_475: BigDecimal = PapMath.bd("475")
        val L_456: BigDecimal = PapMath.bd("456")
        val L_437: BigDecimal = PapMath.bd("437")
        val L_418: BigDecimal = PapMath.bd("418")
        val L_399: BigDecimal = PapMath.bd("399")
        val L_380: BigDecimal = PapMath.bd("380")
        val L_361: BigDecimal = PapMath.bd("361")
        val L_323: BigDecimal = PapMath.bd("323")
        val L_304: BigDecimal = PapMath.bd("304")
        val L_285: BigDecimal = PapMath.bd("285")
        val L_266: BigDecimal = PapMath.bd("266")
        val L_247: BigDecimal = PapMath.bd("247")
        val L_228: BigDecimal = PapMath.bd("228")
        val L_209: BigDecimal = PapMath.bd("209")
        val L_190: BigDecimal = PapMath.bd("190")
        val L_152: BigDecimal = PapMath.bd("152")
        val L_133: BigDecimal = PapMath.bd("133")
        val L_114: BigDecimal = PapMath.bd("114")
        val L_95: BigDecimal = PapMath.bd("95")
        val L_76: BigDecimal = PapMath.bd("76")
        val L_57: BigDecimal = PapMath.bd("57")
        val L_38: BigDecimal = PapMath.bd("38")
        val L_19: BigDecimal = PapMath.bd("19")
        val L_2: BigDecimal = PapMath.bd("2")
        val L_5: BigDecimal = PapMath.bd("5")
        val L_7: BigDecimal = PapMath.bd("7")
        val L_12: BigDecimal = PapMath.bd("12")
        val L_100: BigDecimal = PapMath.bd("100")
        val L_500: BigDecimal = PapMath.bd("500")
        val L_700: BigDecimal = PapMath.bd("700")
        val L_1000: BigDecimal = PapMath.bd("1000")
        val L_10000: BigDecimal = PapMath.bd("10000")
        val L_1_0: BigDecimal = PapMath.bd("1.0")
        val L_106200: BigDecimal = PapMath.bd("106200")
        val L_0_013: BigDecimal = PapMath.bd("0.013")
        val L_0_093: BigDecimal = PapMath.bd("0.093")
        val L_76500: BigDecimal = PapMath.bd("76500")
        val L_0_07: BigDecimal = PapMath.bd("0.07")
        val L_0_023: BigDecimal = PapMath.bd("0.023")
        val L_0_018: BigDecimal = PapMath.bd("0.018")
        val L_0_009: BigDecimal = PapMath.bd("0.009")
        val L_0_0025: BigDecimal = PapMath.bd("0.0025")
        val L_14251: BigDecimal = PapMath.bd("14251")
        val L_35299: BigDecimal = PapMath.bd("35299")
        val L_200000: BigDecimal = PapMath.bd("200000")
        val L_224000: BigDecimal = PapMath.bd("224000")
        val L_12564: BigDecimal = PapMath.bd("12564")
        val L_20350: BigDecimal = PapMath.bd("20350")
        val L_102: BigDecimal = PapMath.bd("102")
        val L_1430: BigDecimal = PapMath.bd("1430")
        val L_10056: BigDecimal = PapMath.bd("10056")
        val L_4260: BigDecimal = PapMath.bd("4260")
        val L_5028: BigDecimal = PapMath.bd("5028")
        val L_0_42: BigDecimal = PapMath.bd("0.42")
        val L_0_45: BigDecimal = PapMath.bd("0.45")
        val L_0_47: BigDecimal = PapMath.bd("0.47")
        val L_1_25: BigDecimal = PapMath.bd("1.25")
        val L_0_75: BigDecimal = PapMath.bd("0.75")
        val L_5_5: BigDecimal = PapMath.bd("5.5")
        val L_11_9: BigDecimal = PapMath.bd("11.9")
        val L_17800: BigDecimal = PapMath.bd("17800")
        val L_952_24: BigDecimal = PapMath.bd("952.24")
        val L_1400: BigDecimal = PapMath.bd("1400")
        val L_70601: BigDecimal = PapMath.bd("70601")
        val L_17799: BigDecimal = PapMath.bd("17799")
        val L_170_74: BigDecimal = PapMath.bd("170.74")
        val L_2397: BigDecimal = PapMath.bd("2397")
        val L_993_86: BigDecimal = PapMath.bd("993.86")
        val L_250000: BigDecimal = PapMath.bd("250000")
        val L_11241_73: BigDecimal = PapMath.bd("11241.73")
        val L_280000: BigDecimal = PapMath.bd("280000")
        val L_18741_70: BigDecimal = PapMath.bd("18741.70")
        val L_24341_68: BigDecimal = PapMath.bd("24341.68")
        val TAB1: Array<BigDecimal> = arrayOf(
        PapMath.ZERO,
        L_0_4,
        L_0_384,
        L_0_368,
        L_0_352,
        L_0_336,
        L_0_32,
        L_0_304,
        L_0_288,
        L_0_272,
        L_0_256,
        L_0_24,
        L_0_224,
        L_0_208,
        L_0_192,
        L_0_176,
        L_0_16,
        L_0_152,
        L_0_144,
        L_0_14,
        L_0_136,
        L_0_132,
        L_0_128,
        L_0_124,
        L_0_12,
        L_0_116,
        L_0_112,
        L_0_108,
        L_0_104,
        L_0_1,
        L_0_096,
        L_0_092,
        L_0_088,
        L_0_084,
        L_0_08,
        L_0_076,
        L_0_072,
        L_0_068,
        L_0_064,
        L_0_06,
        L_0_056,
        L_0_052,
        L_0_048,
        L_0_044,
        L_0_04,
        L_0_036,
        L_0_032,
        L_0_028,
        L_0_024,
        L_0_02,
        L_0_016,
        L_0_012,
        L_0_008,
        L_0_004,
        L_0,
    )
        val TAB2: Array<BigDecimal> = arrayOf(
        PapMath.ZERO,
        L_3000,
        L_2880,
        L_2760,
        L_2640,
        L_2520,
        L_2400,
        L_2280,
        L_2160,
        L_2040,
        L_1920,
        L_1800,
        L_1680,
        L_1560,
        L_1440,
        L_1320,
        L_1200,
        L_1140,
        L_1080,
        L_1050,
        L_1020,
        L_990,
        L_960,
        L_930,
        L_900,
        L_870,
        L_840,
        L_810,
        L_780,
        L_750,
        L_720,
        L_690,
        L_660,
        L_630,
        L_600,
        L_570,
        L_540,
        L_510,
        L_480,
        L_450,
        L_420,
        L_390,
        L_360,
        L_330,
        L_300,
        L_270,
        L_240,
        L_210,
        L_180,
        L_150,
        L_120,
        L_90,
        L_60,
        L_30,
        L_0,
    )
        val TAB3: Array<BigDecimal> = arrayOf(
        PapMath.ZERO,
        L_900,
        L_864,
        L_828,
        L_792,
        L_756,
        L_720,
        L_684,
        L_648,
        L_612,
        L_576,
        L_540,
        L_504,
        L_468,
        L_432,
        L_396,
        L_360,
        L_342,
        L_324,
        L_315,
        L_306,
        L_297,
        L_288,
        L_279,
        L_270,
        L_261,
        L_252,
        L_243,
        L_234,
        L_225,
        L_216,
        L_207,
        L_198,
        L_189,
        L_180,
        L_171,
        L_162,
        L_153,
        L_144,
        L_135,
        L_126,
        L_117,
        L_108,
        L_99,
        L_90,
        L_81,
        L_72,
        L_63,
        L_54,
        L_45,
        L_36,
        L_27,
        L_18,
        L_9,
        L_0,
    )
        val TAB4: Array<BigDecimal> = arrayOf(
        PapMath.ZERO,
        L_0_4,
        L_0_384,
        L_0_368,
        L_0_352,
        L_0_336,
        L_0_32,
        L_0_304,
        L_0_288,
        L_0_272,
        L_0_256,
        L_0_24,
        L_0_224,
        L_0_208,
        L_0_192,
        L_0_176,
        L_0_16,
        L_0_152,
        L_0_144,
        L_0_14,
        L_0_136,
        L_0_132,
        L_0_128,
        L_0_124,
        L_0_12,
        L_0_116,
        L_0_112,
        L_0_108,
        L_0_104,
        L_0_1,
        L_0_096,
        L_0_092,
        L_0_088,
        L_0_084,
        L_0_08,
        L_0_076,
        L_0_072,
        L_0_068,
        L_0_064,
        L_0_06,
        L_0_056,
        L_0_052,
        L_0_048,
        L_0_044,
        L_0_04,
        L_0_036,
        L_0_032,
        L_0_028,
        L_0_024,
        L_0_02,
        L_0_016,
        L_0_012,
        L_0_008,
        L_0_004,
        L_0,
    )
        val TAB5: Array<BigDecimal> = arrayOf(
        PapMath.ZERO,
        L_1900,
        L_1824,
        L_1748,
        L_1672,
        L_1596,
        L_1520,
        L_1444,
        L_1368,
        L_1292,
        L_1216,
        L_1140,
        L_1064,
        L_988,
        L_912,
        L_836,
        L_760,
        L_722,
        L_684,
        L_665,
        L_646,
        L_627,
        L_608,
        L_589,
        L_570,
        L_551,
        L_532,
        L_513,
        L_494,
        L_475,
        L_456,
        L_437,
        L_418,
        L_399,
        L_380,
        L_361,
        L_342,
        L_323,
        L_304,
        L_285,
        L_266,
        L_247,
        L_228,
        L_209,
        L_190,
        L_171,
        L_152,
        L_133,
        L_114,
        L_95,
        L_76,
        L_57,
        L_38,
        L_19,
        L_0,
    )
        val ZAHL1: BigDecimal = PapMath.ONE
        val ZAHL2: BigDecimal = L_2
        val ZAHL5: BigDecimal = L_5
        val ZAHL7: BigDecimal = L_7
        val ZAHL12: BigDecimal = L_12
        val ZAHL100: BigDecimal = L_100
        val ZAHL360: BigDecimal = L_360
        val ZAHL500: BigDecimal = L_500
        val ZAHL700: BigDecimal = L_700
        val ZAHL1000: BigDecimal = L_1000
        val ZAHL10000: BigDecimal = L_10000
    }

    var af: Int = 1
    var AJAHR: Int = 0
    var ALTER1: Int = 0
    var ALV: Int = 0
    var f: BigDecimal = L_1_0
    var JFREIB: BigDecimal = PapMath.ZERO
    var JHINZU: BigDecimal = PapMath.ZERO
    var JRE4: BigDecimal = PapMath.ZERO
    var JRE4ENT: BigDecimal = PapMath.ZERO
    var JVBEZ: BigDecimal = PapMath.ZERO
    var KRV: Int = 0
    var KVZ: BigDecimal = PapMath.ZERO
    var LZZ: Int = 1
    var LZZFREIB: BigDecimal = PapMath.ZERO
    var LZZHINZU: BigDecimal = PapMath.ZERO
    var MBV: BigDecimal = PapMath.ZERO
    var PKPV: BigDecimal = PapMath.ZERO
    var PKPVAGZ: BigDecimal = PapMath.ZERO
    var PKV: Int = 0
    var PVA: BigDecimal = PapMath.ZERO
    var PVS: Int = 0
    var PVZ: Int = 0
    var R: Int = 0
    var RE4: BigDecimal = PapMath.ZERO
    var SONSTB: BigDecimal = PapMath.ZERO
    var SONSTENT: BigDecimal = PapMath.ZERO
    var STERBE: BigDecimal = PapMath.ZERO
    var STKL: Int = 1
    var VBEZ: BigDecimal = PapMath.ZERO
    var VBEZM: BigDecimal = PapMath.ZERO
    var VBEZS: BigDecimal = PapMath.ZERO
    var VBS: BigDecimal = PapMath.ZERO
    var VJAHR: Int = 0
    var ZKF: BigDecimal = PapMath.ZERO
    var ZMVB: Int = 0
    var ALTE: BigDecimal = PapMath.ZERO
    var ANP: BigDecimal = PapMath.ZERO
    var ANTEIL1: BigDecimal = PapMath.ZERO
    var AVSATZAN: BigDecimal = PapMath.ZERO
    var BBGKV: BigDecimal = PapMath.ZERO
    var BBGPV: BigDecimal = PapMath.ZERO
    var BBGRVALV: BigDecimal = PapMath.ZERO
    var BMG: BigDecimal = PapMath.ZERO
    var DIFF: BigDecimal = PapMath.ZERO
    var EFA: BigDecimal = PapMath.ZERO
    var FVB: BigDecimal = PapMath.ZERO
    var FVBSO: BigDecimal = PapMath.ZERO
    var FVBZ: BigDecimal = PapMath.ZERO
    var FVBZSO: BigDecimal = PapMath.ZERO
    var GFB: BigDecimal = PapMath.ZERO
    var HBALTE: BigDecimal = PapMath.ZERO
    var HFVB: BigDecimal = PapMath.ZERO
    var HFVBZ: BigDecimal = PapMath.ZERO
    var HFVBZSO: BigDecimal = PapMath.ZERO
    var HOCH: BigDecimal = PapMath.ZERO
    var J: Int = 0
    var JBMG: BigDecimal = PapMath.ZERO
    var JLFREIB: BigDecimal = PapMath.ZERO
    var JLHINZU: BigDecimal = PapMath.ZERO
    var JW: BigDecimal = PapMath.ZERO
    var K: Int = 0
    var KFB: BigDecimal = PapMath.ZERO
    var KVSATZAN: BigDecimal = PapMath.ZERO
    var KZTAB: Int = 0
    var LSTJAHR: BigDecimal = PapMath.ZERO
    var LSTOSO: BigDecimal = PapMath.ZERO
    var LSTSO: BigDecimal = PapMath.ZERO
    var MIST: BigDecimal = PapMath.ZERO
    var PKPVAGZJ: BigDecimal = PapMath.ZERO
    var PVSATZAN: BigDecimal = PapMath.ZERO
    var RVSATZAN: BigDecimal = PapMath.ZERO
    var RW: BigDecimal = PapMath.ZERO
    var SAP: BigDecimal = PapMath.ZERO
    var SOLZFREI: BigDecimal = PapMath.ZERO
    var SOLZJ: BigDecimal = PapMath.ZERO
    var SOLZMIN: BigDecimal = PapMath.ZERO
    var SOLZSBMG: BigDecimal = PapMath.ZERO
    var SOLZSZVE: BigDecimal = PapMath.ZERO
    var ST: BigDecimal = PapMath.ZERO
    var ST1: BigDecimal = PapMath.ZERO
    var ST2: BigDecimal = PapMath.ZERO
    var VBEZB: BigDecimal = PapMath.ZERO
    var VBEZBSO: BigDecimal = PapMath.ZERO
    var VERGL: BigDecimal = PapMath.ZERO
    var VSPHB: BigDecimal = PapMath.ZERO
    var VSP: BigDecimal = PapMath.ZERO
    var VSPN: BigDecimal = PapMath.ZERO
    var VSPALV: BigDecimal = PapMath.ZERO
    var VSPKVPV: BigDecimal = PapMath.ZERO
    var VSPKV: BigDecimal = PapMath.ZERO
    var VSPPV: BigDecimal = PapMath.ZERO
    var VSPR: BigDecimal = PapMath.ZERO
    var W1STKL5: BigDecimal = PapMath.ZERO
    var W2STKL5: BigDecimal = PapMath.ZERO
    var W3STKL5: BigDecimal = PapMath.ZERO
    var W4STKL5: BigDecimal = PapMath.ZERO
    var X: BigDecimal = PapMath.ZERO
    var Y: BigDecimal = PapMath.ZERO
    var ZRE4: BigDecimal = PapMath.ZERO
    var ZRE4J: BigDecimal = PapMath.ZERO
    var ZRE4VP: BigDecimal = PapMath.ZERO
    var ZRE4VPR: BigDecimal = PapMath.ZERO
    var ZTABFB: BigDecimal = PapMath.ZERO
    var ZVBEZ: BigDecimal = PapMath.ZERO
    var ZVBEZJ: BigDecimal = PapMath.ZERO
    var ZVE: BigDecimal = PapMath.ZERO
    var ZX: BigDecimal = PapMath.ZERO
    var ZZX: BigDecimal = PapMath.ZERO
    var BK: BigDecimal = PapMath.ZERO
    var BKS: BigDecimal = PapMath.ZERO
    var LSTLZZ: BigDecimal = PapMath.ZERO
    var SOLZLZZ: BigDecimal = PapMath.ZERO
    var SOLZS: BigDecimal = PapMath.ZERO
    var STS: BigDecimal = PapMath.ZERO
    var VFRB: BigDecimal = PapMath.ZERO
    var VFRBS1: BigDecimal = PapMath.ZERO
    var VFRBS2: BigDecimal = PapMath.ZERO
    var WVFRB: BigDecimal = PapMath.ZERO
    var WVFRBO: BigDecimal = PapMath.ZERO
    var WVFRBM: BigDecimal = PapMath.ZERO

    /** Set a PAP input by name from its decimal string. */
    override fun setInput(name: String, value: String) {
        when (name) {
            "af" -> af = value.toInt()
            "AJAHR" -> AJAHR = value.toInt()
            "ALTER1" -> ALTER1 = value.toInt()
            "ALV" -> ALV = value.toInt()
            "f" -> f = PapMath.bd(value)
            "JFREIB" -> JFREIB = PapMath.bd(value)
            "JHINZU" -> JHINZU = PapMath.bd(value)
            "JRE4" -> JRE4 = PapMath.bd(value)
            "JRE4ENT" -> JRE4ENT = PapMath.bd(value)
            "JVBEZ" -> JVBEZ = PapMath.bd(value)
            "KRV" -> KRV = value.toInt()
            "KVZ" -> KVZ = PapMath.bd(value)
            "LZZ" -> LZZ = value.toInt()
            "LZZFREIB" -> LZZFREIB = PapMath.bd(value)
            "LZZHINZU" -> LZZHINZU = PapMath.bd(value)
            "MBV" -> MBV = PapMath.bd(value)
            "PKPV" -> PKPV = PapMath.bd(value)
            "PKPVAGZ" -> PKPVAGZ = PapMath.bd(value)
            "PKV" -> PKV = value.toInt()
            "PVA" -> PVA = PapMath.bd(value)
            "PVS" -> PVS = value.toInt()
            "PVZ" -> PVZ = value.toInt()
            "R" -> R = value.toInt()
            "RE4" -> RE4 = PapMath.bd(value)
            "SONSTB" -> SONSTB = PapMath.bd(value)
            "SONSTENT" -> SONSTENT = PapMath.bd(value)
            "STERBE" -> STERBE = PapMath.bd(value)
            "STKL" -> STKL = value.toInt()
            "VBEZ" -> VBEZ = PapMath.bd(value)
            "VBEZM" -> VBEZM = PapMath.bd(value)
            "VBEZS" -> VBEZS = PapMath.bd(value)
            "VBS" -> VBS = PapMath.bd(value)
            "VJAHR" -> VJAHR = value.toInt()
            "ZKF" -> ZKF = PapMath.bd(value)
            "ZMVB" -> ZMVB = value.toInt()
            else -> error("Unknown PAP input $name")
        }
    }

    /** Read a STANDARD PAP output by name. */
    override fun getOutput(name: String): BigDecimal = when (name) {
        "BK" -> BK
        "BKS" -> BKS
        "LSTLZZ" -> LSTLZZ
        "SOLZLZZ" -> SOLZLZZ
        "SOLZS" -> SOLZS
        "STS" -> STS
        else -> error("Unknown PAP output $name")
    }

    override fun MAIN() {
        MPARA()
        MRE4JL()
        VBEZBSO = PapMath.ZERO
        MRE4()
        MRE4ABZ()
        MBERECH()
        MSONST()
    }

    private fun MPARA() {
        BBGRVALV = L_106200
        AVSATZAN = L_0_013
        RVSATZAN = L_0_093
        BBGKV = L_76500
        BBGPV = L_76500
        KVSATZAN = ((PapMath.divideExact(PapMath.divideExact(KVZ, ZAHL2), ZAHL100)) + L_0_07)
        if (PVS == 1) {
            PVSATZAN = L_0_023
        } else {
            PVSATZAN = L_0_018
        }
        if (PVZ == 1) {
            PVSATZAN = (PVSATZAN + L_0_009)
        } else {
            PVSATZAN = (PVSATZAN - (PVA * L_0_0025))
        }
        W1STKL5 = L_14251
        W2STKL5 = L_35299
        W3STKL5 = L_200000
        W4STKL5 = L_224000
        GFB = L_12564
        SOLZFREI = L_20350
    }

    private fun MRE4JL() {
        if (LZZ == 1) {
            ZRE4J = PapMath.divide(RE4, ZAHL100, 2, PapRound.DOWN)
            ZVBEZJ = PapMath.divide(VBEZ, ZAHL100, 2, PapRound.DOWN)
            JLFREIB = PapMath.divide(LZZFREIB, ZAHL100, 2, PapRound.DOWN)
            JLHINZU = PapMath.divide(LZZHINZU, ZAHL100, 2, PapRound.DOWN)
        } else {
            if (LZZ == 2) {
                ZRE4J = PapMath.divide(((RE4 * ZAHL12)), ZAHL100, 2, PapRound.DOWN)
                ZVBEZJ = PapMath.divide(((VBEZ * ZAHL12)), ZAHL100, 2, PapRound.DOWN)
                JLFREIB = PapMath.divide(((LZZFREIB * ZAHL12)), ZAHL100, 2, PapRound.DOWN)
                JLHINZU = PapMath.divide(((LZZHINZU * ZAHL12)), ZAHL100, 2, PapRound.DOWN)
            } else {
                if (LZZ == 3) {
                    ZRE4J = PapMath.divide(((RE4 * ZAHL360)), ZAHL700, 2, PapRound.DOWN)
                    ZVBEZJ = PapMath.divide(((VBEZ * ZAHL360)), ZAHL700, 2, PapRound.DOWN)
                    JLFREIB = PapMath.divide(((LZZFREIB * ZAHL360)), ZAHL700, 2, PapRound.DOWN)
                    JLHINZU = PapMath.divide(((LZZHINZU * ZAHL360)), ZAHL700, 2, PapRound.DOWN)
                } else {
                    ZRE4J = PapMath.divide(((RE4 * ZAHL360)), ZAHL100, 2, PapRound.DOWN)
                    ZVBEZJ = PapMath.divide(((VBEZ * ZAHL360)), ZAHL100, 2, PapRound.DOWN)
                    JLFREIB = PapMath.divide(((LZZFREIB * ZAHL360)), ZAHL100, 2, PapRound.DOWN)
                    JLHINZU = PapMath.divide(((LZZHINZU * ZAHL360)), ZAHL100, 2, PapRound.DOWN)
                }
            }
        }
        if (af == 0) {
            f = PapMath.bd(1)
        }
    }

    private fun MRE4() {
        if (PapMath.cmp(ZVBEZJ, PapMath.ZERO) == 0) {
            FVBZ = PapMath.ZERO
            FVB = PapMath.ZERO
            FVBZSO = PapMath.ZERO
            FVBSO = PapMath.ZERO
        } else {
            if (VJAHR < 2006) {
                J = 1
            } else {
                if (VJAHR < 2058) {
                    J = (VJAHR - 2004)
                } else {
                    J = 54
                }
            }
            if (LZZ == 1) {
                VBEZB = (((VBEZM * PapMath.bd(ZMVB))) + VBEZS)
                HFVB = PapMath.setScale((PapMath.divideExact(TAB2[J], ZAHL12) * PapMath.bd(ZMVB)), 0, PapRound.UP)
                FVBZ = PapMath.setScale((PapMath.divideExact(TAB3[J], ZAHL12) * PapMath.bd(ZMVB)), 0, PapRound.UP)
            } else {
                VBEZB = PapMath.setScale(((((VBEZM * ZAHL12)) + VBEZS)), 2, PapRound.DOWN)
                HFVB = TAB2[J]
                FVBZ = TAB3[J]
            }
            FVB = PapMath.setScale(PapMath.divideExact((((VBEZB * TAB1[J]))), ZAHL100), 2, PapRound.UP)
            if (PapMath.cmp(FVB, HFVB) == 1) {
                FVB = HFVB
            }
            if (PapMath.cmp(FVB, ZVBEZJ) == 1) {
                FVB = ZVBEZJ
            }
            FVBSO = PapMath.setScale(((FVB + PapMath.divideExact(((VBEZBSO * TAB1[J])), ZAHL100))), 2, PapRound.UP)
            if (PapMath.cmp(FVBSO, TAB2[J]) == 1) {
                FVBSO = TAB2[J]
            }
            HFVBZSO = PapMath.setScale((((PapMath.divideExact(((VBEZB + VBEZBSO)), ZAHL100)) - FVBSO)), 2, PapRound.DOWN)
            FVBZSO = PapMath.setScale(((FVBZ + PapMath.divideExact((VBEZBSO), ZAHL100))), 0, PapRound.UP)
            if (PapMath.cmp(FVBZSO, HFVBZSO) == 1) {
                FVBZSO = PapMath.setScale(HFVBZSO, 0, PapRound.UP)
            }
            if (PapMath.cmp(FVBZSO, TAB3[J]) == 1) {
                FVBZSO = TAB3[J]
            }
            HFVBZ = PapMath.setScale((((PapMath.divideExact(VBEZB, ZAHL100)) - FVB)), 2, PapRound.DOWN)
            if (PapMath.cmp(FVBZ, HFVBZ) == 1) {
                FVBZ = PapMath.setScale(HFVBZ, 0, PapRound.UP)
            }
        }
        MRE4ALTE()
    }

    private fun MRE4ALTE() {
        if (ALTER1 == 0) {
            ALTE = PapMath.ZERO
        } else {
            if (AJAHR < 2006) {
                K = 1
            } else {
                if (AJAHR < 2058) {
                    K = (AJAHR - 2004)
                } else {
                    K = 54
                }
            }
            BMG = (ZRE4J - ZVBEZJ)
            ALTE = PapMath.setScale(((BMG * TAB4[K])), 0, PapRound.UP)
            HBALTE = TAB5[K]
            if (PapMath.cmp(ALTE, HBALTE) == 1) {
                ALTE = HBALTE
            }
        }
    }

    private fun MRE4ABZ() {
        ZRE4 = PapMath.setScale((((((ZRE4J - FVB) - ALTE) - JLFREIB) + JLHINZU)), 2, PapRound.DOWN)
        if (PapMath.cmp(ZRE4, PapMath.ZERO) == (-1)) {
            ZRE4 = PapMath.ZERO
        }
        ZRE4VP = ZRE4J
        ZVBEZ = PapMath.setScale((ZVBEZJ - FVB), 2, PapRound.DOWN)
        if (PapMath.cmp(ZVBEZ, PapMath.ZERO) == (-1)) {
            ZVBEZ = PapMath.ZERO
        }
    }

    private fun MBERECH() {
        MZTABFB()
        VFRB = PapMath.setScale(((((ANP + (FVB + FVBZ))) * ZAHL100)), 0, PapRound.DOWN)
        MLSTJAHR()
        WVFRB = PapMath.setScale(((((ZVE - GFB)) * ZAHL100)), 0, PapRound.DOWN)
        if (PapMath.cmp(WVFRB, PapMath.ZERO) == (-1)) {
            WVFRB = PapMath.ZERO
        }
        LSTJAHR = PapMath.setScale(((ST * f)), 0, PapRound.DOWN)
        UPLSTLZZ()
        if (PapMath.cmp(ZKF, PapMath.ZERO) == 1) {
            ZTABFB = (ZTABFB + KFB)
            MRE4ABZ()
            MLSTJAHR()
            JBMG = PapMath.setScale(((ST * f)), 0, PapRound.DOWN)
        } else {
            JBMG = LSTJAHR
        }
        MSOLZ()
    }

    private fun MZTABFB() {
        ANP = PapMath.ZERO
        if ((PapMath.cmp(ZVBEZ, PapMath.ZERO) >= 0) && (PapMath.cmp(ZVBEZ, FVBZ) == (-1))) {
            FVBZ = PapMath.setScale(ZVBEZ, 0, PapRound.DOWN)
        }
        if (STKL < 6) {
            if (PapMath.cmp(ZVBEZ, PapMath.ZERO) == 1) {
                if (PapMath.cmp(((ZVBEZ - FVBZ)), L_102) == (-1)) {
                    ANP = PapMath.setScale(((ZVBEZ - FVBZ)), 0, PapRound.UP)
                } else {
                    ANP = L_102
                }
            }
        } else {
            FVBZ = PapMath.ZERO
            FVBZSO = PapMath.ZERO
        }
        if (STKL < 6) {
            if (PapMath.cmp(ZRE4, ZVBEZ) == 1) {
                if (PapMath.cmp((ZRE4 - ZVBEZ), L_1430) == (-1)) {
                    ANP = PapMath.setScale(((ANP + ZRE4) - ZVBEZ), 0, PapRound.UP)
                } else {
                    ANP = (ANP + L_1430)
                }
            }
        }
        KZTAB = 1
        if (STKL == 1) {
            SAP = L_36
            KFB = PapMath.setScale(((ZKF * L_10056)), 0, PapRound.DOWN)
        } else {
            if (STKL == 2) {
                EFA = L_4260
                SAP = L_36
                KFB = PapMath.setScale(((ZKF * L_10056)), 0, PapRound.DOWN)
            } else {
                if (STKL == 3) {
                    KZTAB = 2
                    SAP = L_36
                    KFB = PapMath.setScale(((ZKF * L_10056)), 0, PapRound.DOWN)
                } else {
                    if (STKL == 4) {
                        SAP = L_36
                        KFB = PapMath.setScale(((ZKF * L_5028)), 0, PapRound.DOWN)
                    } else {
                        if (STKL == 5) {
                            SAP = L_36
                            KFB = PapMath.ZERO
                        } else {
                            KFB = PapMath.ZERO
                        }
                    }
                }
            }
        }
        ZTABFB = PapMath.setScale(((((EFA + ANP) + SAP) + FVBZ)), 2, PapRound.DOWN)
    }

    private fun MLSTJAHR() {
        UPEVP()
        ZVE = ((ZRE4 - ZTABFB) - VSP)
        UPMLST()
    }

    private fun UPLSTLZZ() {
        JW = (LSTJAHR * ZAHL100)
        UPANTEIL()
        LSTLZZ = ANTEIL1
    }

    private fun UPMLST() {
        if (PapMath.cmp(ZVE, ZAHL1) == (-1)) {
            ZVE = PapMath.ZERO
            X = PapMath.ZERO
        } else {
            X = PapMath.setScale((PapMath.divideExact(ZVE, PapMath.bd(KZTAB))), 0, PapRound.DOWN)
        }
        if (STKL < 5) {
            UPTAB27()
        } else {
            MST5_6()
        }
    }

    private fun UPEVP() {
        if (KRV == 1) {
            VSPR = PapMath.ZERO
        } else {
            if (PapMath.cmp(ZRE4VP, BBGRVALV) == 1) {
                ZRE4VPR = BBGRVALV
            } else {
                ZRE4VPR = ZRE4VP
            }
            VSPR = PapMath.setScale(((ZRE4VPR * RVSATZAN)), 2, PapRound.DOWN)
        }
        MVSPKVPV()
        if (ALV == 1) {
        } else {
            if (STKL == 6) {
            } else {
                MVSPHB()
            }
        }
    }

    private fun MVSPKVPV() {
        if (PKV > 0) {
            MPRIVAT()
        } else {
            if (PapMath.cmp(ZRE4VP, BBGKV) == 1) {
                ZRE4VPR = BBGKV
            } else {
                ZRE4VPR = ZRE4VP
            }
            VSPKV = PapMath.setScale((ZRE4VPR * KVSATZAN), 2, PapRound.DOWN)
            if (PapMath.cmp(ZRE4VP, BBGPV) == 1) {
                ZRE4VPR = BBGPV
            } else {
                ZRE4VPR = ZRE4VP
            }
            VSPPV = PapMath.setScale((ZRE4VPR * PVSATZAN), 2, PapRound.DOWN)
            VSPKVPV = (VSPKV + VSPPV)
        }
        VSP = PapMath.setScale((VSPKVPV + VSPR), 0, PapRound.UP)
    }

    private fun MPRIVAT() {
        if (STKL == 6) {
            VSPKVPV = PapMath.ZERO
        } else {
            PKPVAGZJ = PapMath.setScale(PapMath.divideExact((PKPVAGZ * ZAHL12), ZAHL100), 2, PapRound.DOWN)
            VSPKVPV = PapMath.setScale(PapMath.divideExact((PKPV * ZAHL12), ZAHL100), 2, PapRound.DOWN)
            VSPKVPV = (VSPKVPV - PKPVAGZJ)
            if (PapMath.cmp(VSPKVPV, PapMath.ZERO) == (-1)) {
                VSPKVPV = PapMath.ZERO
            }
        }
    }

    private fun MVSPHB() {
        if (PapMath.cmp(ZRE4VP, BBGRVALV) == 1) {
            ZRE4VPR = BBGRVALV
        } else {
            ZRE4VPR = ZRE4VP
        }
        VSPALV = PapMath.setScale((AVSATZAN * ZRE4VPR), 2, PapRound.DOWN)
        VSPHB = PapMath.setScale((VSPALV + VSPKVPV), 2, PapRound.DOWN)
        if (PapMath.cmp(VSPHB, L_1900) == 1) {
            VSPHB = L_1900
        }
        VSPN = PapMath.setScale((VSPR + VSPHB), 0, PapRound.UP)
        if (PapMath.cmp(VSPN, VSP) == 1) {
            VSP = VSPN
        }
    }

    private fun MST5_6() {
        ZZX = X
        if (PapMath.cmp(ZZX, W2STKL5) == 1) {
            ZX = W2STKL5
            UP5_6()
            if (PapMath.cmp(ZZX, W3STKL5) == 1) {
                ST = PapMath.setScale(((ST + (((W3STKL5 - W2STKL5)) * L_0_42))), 0, PapRound.DOWN)
                if (PapMath.cmp(ZZX, W4STKL5) == 1) {
                    ST = PapMath.setScale(((ST + (((W4STKL5 - W3STKL5)) * L_0_45))), 0, PapRound.DOWN)
                    ST = PapMath.setScale(((ST + (((ZZX - W4STKL5)) * L_0_47))), 0, PapRound.DOWN)
                } else {
                    ST = PapMath.setScale(((ST + (((ZZX - W3STKL5)) * L_0_45))), 0, PapRound.DOWN)
                }
            } else {
                ST = PapMath.setScale(((ST + (((ZZX - W2STKL5)) * L_0_42))), 0, PapRound.DOWN)
            }
        } else {
            ZX = ZZX
            UP5_6()
            if (PapMath.cmp(ZZX, W1STKL5) == 1) {
                VERGL = ST
                ZX = W1STKL5
                UP5_6()
                HOCH = PapMath.setScale(((ST + (((ZZX - W1STKL5)) * L_0_42))), 0, PapRound.DOWN)
                if (PapMath.cmp(HOCH, VERGL) == (-1)) {
                    ST = HOCH
                } else {
                    ST = VERGL
                }
            }
        }
    }

    private fun UP5_6() {
        X = PapMath.setScale(((ZX * L_1_25)), 0, PapRound.DOWN)
        UPTAB27()
        ST1 = ST
        X = PapMath.setScale(((ZX * L_0_75)), 0, PapRound.DOWN)
        UPTAB27()
        ST2 = ST
        DIFF = (((ST1 - ST2)) * ZAHL2)
        MIST = PapMath.setScale(((ZX * L_0_14)), 0, PapRound.DOWN)
        if (PapMath.cmp(MIST, DIFF) == 1) {
            ST = MIST
        } else {
            ST = DIFF
        }
    }

    private fun MSOLZ() {
        SOLZFREI = ((SOLZFREI * PapMath.bd(KZTAB)))
        if (PapMath.cmp(JBMG, SOLZFREI) == 1) {
            SOLZJ = PapMath.setScale(PapMath.divideExact(((JBMG * L_5_5)), ZAHL100), 2, PapRound.DOWN)
            SOLZMIN = PapMath.setScale(PapMath.divideExact((((JBMG - SOLZFREI)) * L_11_9), ZAHL100), 2, PapRound.DOWN)
            if (PapMath.cmp(SOLZMIN, SOLZJ) == (-1)) {
                SOLZJ = SOLZMIN
            }
            JW = PapMath.setScale((SOLZJ * ZAHL100), 0, PapRound.DOWN)
            UPANTEIL()
            SOLZLZZ = ANTEIL1
        } else {
            SOLZLZZ = PapMath.ZERO
        }
        if (R > 0) {
            JW = (JBMG * ZAHL100)
            UPANTEIL()
            BK = ANTEIL1
        } else {
            BK = PapMath.ZERO
        }
    }

    private fun UPANTEIL() {
        if (LZZ == 1) {
            ANTEIL1 = JW
        } else {
            if (LZZ == 2) {
                ANTEIL1 = PapMath.divide(JW, ZAHL12, 0, PapRound.DOWN)
            } else {
                if (LZZ == 3) {
                    ANTEIL1 = PapMath.divide(((JW * ZAHL7)), ZAHL360, 0, PapRound.DOWN)
                } else {
                    ANTEIL1 = PapMath.divide(JW, ZAHL360, 0, PapRound.DOWN)
                }
            }
        }
    }

    private fun MSONST() {
        LZZ = 1
        if (ZMVB == 0) {
            ZMVB = 12
        }
        if ((PapMath.cmp(SONSTB, PapMath.ZERO) == 0) && (PapMath.cmp(MBV, PapMath.ZERO) == 0)) {
            LSTSO = PapMath.ZERO
            STS = PapMath.ZERO
            SOLZS = PapMath.ZERO
            BKS = PapMath.ZERO
        } else {
            MOSONST()
            ZRE4J = PapMath.setScale((PapMath.divideExact(((JRE4 + SONSTB)), ZAHL100)), 2, PapRound.DOWN)
            ZVBEZJ = PapMath.setScale((PapMath.divideExact(((JVBEZ + VBS)), ZAHL100)), 2, PapRound.DOWN)
            VBEZBSO = STERBE
            MRE4SONST()
            MLSTJAHR()
            WVFRBM = PapMath.setScale((((ZVE - GFB)) * ZAHL100), 2, PapRound.DOWN)
            if (PapMath.cmp(WVFRBM, PapMath.ZERO) == (-1)) {
                WVFRBM = PapMath.ZERO
            }
            LSTSO = (ST * ZAHL100)
            STS = (PapMath.divide(((LSTSO - LSTOSO) * f), ZAHL100, 0, PapRound.DOWN) * ZAHL100)
            STSMIN()
        }
    }

    private fun STSMIN() {
        if (PapMath.cmp(STS, PapMath.ZERO) == (-1)) {
            if (PapMath.cmp(MBV, PapMath.ZERO) == 0) {
            } else {
                LSTLZZ = (LSTLZZ + STS)
                if (PapMath.cmp(LSTLZZ, PapMath.ZERO) == (-1)) {
                    LSTLZZ = PapMath.ZERO
                }
                SOLZLZZ = PapMath.setScale((SOLZLZZ + (STS * PapMath.divideExact(L_5_5, ZAHL100))), 0, PapRound.DOWN)
                if (PapMath.cmp(SOLZLZZ, PapMath.ZERO) == (-1)) {
                    SOLZLZZ = PapMath.ZERO
                }
                BK = (BK + STS)
                if (PapMath.cmp(BK, PapMath.ZERO) == (-1)) {
                    BK = PapMath.ZERO
                }
            }
            STS = PapMath.ZERO
            SOLZS = PapMath.ZERO
        } else {
            MSOLZSTS()
        }
        if (R > 0) {
            BKS = STS
        } else {
            BKS = PapMath.ZERO
        }
    }

    private fun MSOLZSTS() {
        if (PapMath.cmp(ZKF, PapMath.ZERO) == 1) {
            SOLZSZVE = (ZVE - KFB)
        } else {
            SOLZSZVE = ZVE
        }
        if (PapMath.cmp(SOLZSZVE, PapMath.ONE) == (-1)) {
            SOLZSZVE = PapMath.ZERO
            X = PapMath.ZERO
        } else {
            X = PapMath.divide(SOLZSZVE, PapMath.bd(KZTAB), 0, PapRound.DOWN)
        }
        if (STKL < 5) {
            UPTAB27()
        } else {
            MST5_6()
        }
        SOLZSBMG = PapMath.setScale((ST * f), 0, PapRound.DOWN)
        if (PapMath.cmp(SOLZSBMG, SOLZFREI) == 1) {
            SOLZS = PapMath.divide((STS * L_5_5), ZAHL100, 0, PapRound.DOWN)
        } else {
            SOLZS = PapMath.ZERO
        }
    }

    private fun MOSONST() {
        ZRE4J = PapMath.setScale((PapMath.divideExact(JRE4, ZAHL100)), 2, PapRound.DOWN)
        ZVBEZJ = PapMath.setScale((PapMath.divideExact(JVBEZ, ZAHL100)), 2, PapRound.DOWN)
        JLFREIB = PapMath.divide(JFREIB, ZAHL100, 2, PapRound.DOWN)
        JLHINZU = PapMath.divide(JHINZU, ZAHL100, 2, PapRound.DOWN)
        MRE4()
        MRE4ABZ()
        ZRE4VP = (ZRE4VP - PapMath.divideExact(JRE4ENT, ZAHL100))
        MZTABFB()
        VFRBS1 = PapMath.setScale(((((ANP + (FVB + FVBZ))) * ZAHL100)), 2, PapRound.DOWN)
        MLSTJAHR()
        WVFRBO = PapMath.setScale(((((ZVE - GFB)) * ZAHL100)), 2, PapRound.DOWN)
        if (PapMath.cmp(WVFRBO, PapMath.ZERO) == (-1)) {
            WVFRBO = PapMath.ZERO
        }
        LSTOSO = (ST * ZAHL100)
    }

    private fun MRE4SONST() {
        MRE4()
        FVB = FVBSO
        MRE4ABZ()
        ZRE4VP = (((ZRE4VP + PapMath.divideExact(MBV, ZAHL100)) - PapMath.divideExact(JRE4ENT, ZAHL100)) - PapMath.divideExact(SONSTENT, ZAHL100))
        FVBZ = FVBZSO
        MZTABFB()
        VFRBS2 = ((((((((ANP + FVB) + FVBZ))) * ZAHL100))) - VFRBS1)
    }

    private fun UPTAB27() {
        if (PapMath.cmp(X, (GFB + ZAHL1)) == (-1)) {
            ST = PapMath.ZERO
        } else {
            if (PapMath.cmp(X, L_17800) == (-1)) {
                Y = PapMath.divide(((X - GFB)), ZAHL10000, 6, PapRound.DOWN)
                RW = (Y * L_952_24)
                RW = (RW + L_1400)
                ST = PapMath.setScale(((RW * Y)), 0, PapRound.DOWN)
            } else {
                if (PapMath.cmp(X, L_70601) == (-1)) {
                    Y = PapMath.divide(((X - L_17799)), ZAHL10000, 6, PapRound.DOWN)
                    RW = (Y * L_170_74)
                    RW = (RW + L_2397)
                    RW = (RW * Y)
                    ST = PapMath.setScale(((RW + L_993_86)), 0, PapRound.DOWN)
                } else {
                    if (PapMath.cmp(X, L_250000) == (-1)) {
                        ST = PapMath.setScale(((((X * L_0_42)) - L_11241_73)), 0, PapRound.DOWN)
                    } else {
                        if (PapMath.cmp(X, L_280000) == (-1)) {
                            ST = PapMath.setScale(((((X * L_0_45)) - L_18741_70)), 0, PapRound.DOWN)
                        } else {
                            ST = PapMath.setScale(((((X * L_0_47)) - L_24341_68)), 0, PapRound.DOWN)
                        }
                    }
                }
            }
        }
        ST = (ST * PapMath.bd(KZTAB))
    }

    /** Para 32a (1) and (5) EStG as this program holds them: MPARA, then UPTAB27 on X = zvE / KZTAB in whole euros. */
    override fun incomeTaxTariff(zve: BigDecimal, splitting: Boolean): BigDecimal {
        MPARA()
        KZTAB = if (splitting) 2 else 1
        X = if (PapMath.cmp(zve, PapMath.ONE) == -1) PapMath.ZERO else PapMath.divide(zve, PapMath.bd(KZTAB), 0, PapRound.DOWN)
        UPTAB27()
        return ST
    }

    /** SolZG paras 3 and 4 as this program holds them: MSOLZ on a year's income tax JBMG (whole euros), LZZ 1; in cents. */
    override fun solidaritySurchargeCents(incomeTax: BigDecimal, splitting: Boolean): BigDecimal {
        MPARA()
        KZTAB = if (splitting) 2 else 1
        LZZ = 1
        R = 0
        JBMG = incomeTax
        MSOLZ()
        return SOLZLZZ
    }

    /** Paras 9a Satz 1 Nr. 1 a and 10c EStG as this program holds them: ANP and SAP of MZTABFB, tax class I, a year's pay of 100,000 euros. */
    override fun pauschbetraege(): Pair<BigDecimal, BigDecimal> {
        MPARA()
        STKL = 1
        ZRE4 = PapMath.bd(100000)
        ZVBEZ = PapMath.ZERO
        MZTABFB()
        return ANP to SAP
    }
}
