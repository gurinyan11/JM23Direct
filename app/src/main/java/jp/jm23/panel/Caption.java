package jp.jm23.panel;

/** Stable identifiers separate the displayed name from the value and its unit. */
enum Caption {
    INTAKE("INTAKE","吸気温"), COOLANT("COOLANT","水温"),
    MAP("MAP","吸気絶対圧"), LOAD("LOAD","負荷率"),
    RANGE("RANGE","航続距離"), AVG("AVG","平均燃費"),
    BAT("BAT","電圧"), ODO("ODO","累計距離"), CONTROL("CONTROL 1","燃料制御1"),
    FL("FL","左前輪"), FR("FR","右前輪"), RL("RL","左後輪"), RR("RR","右後輪"),
    ROLL("ROLL","ロール"), PITCH("PITCH","ピッチ"),
    LEFT("L","左"), RIGHT("R","右"), UP("UP","上"), DOWN("DN","下"),
    OPEN("OPEN LOOP","オープンループ"), CLOSED("CLOSED LOOP","クローズドループ"),
    CUT("CUT / LOAD","燃料カット／負荷"), OPEN_FAIL("OPEN FAULT","オープン異常"),
    CLOSED_FAIL("CLOSED FAULT","クローズド異常"), STATE("STATE ","状態 ");
    final String en,ja;
    Caption(String en,String ja){this.en=en;this.ja=ja;}
    String nameFor(boolean japanese){return japanese?ja:en;}
}
