package cn.offercheck;

enum Term {
    SALARY("salary", "固定月薪", "每月不含绩效、提成和补贴的固定底薪是多少？试用期与转正后分别如何计算？"),
    DAILY("daily", "实习日薪", "每天的固定报酬是多少？出勤天数和结算周期如何计算？"),
    FEE("fee", "入职费用", "入职前是否需要个人付款、垫资或办理贷款？请说明收费主体、用途和退款条件，并提供书面依据。"),
    PROBATION("probation", "试用期", "试用期具体有多久？起止日期、期间工资与转正标准能否写入录用文件？"),
    CITY("city", "工作城市", "入职后的实际办公城市和地址是哪里？是否涉及异地派驻或调动？"),
    REST("rest", "休息制度", "正常工作周如何安排休息日？如遇加班，如何安排调休或结算加班费？"),
    MONTHS("months", "薪资月数", "额外发放的月薪有何条件？入职不足一年是否按比例发放？"),
    INSURANCE("insurance", "社保起缴", "社保从哪个月开始由哪个主体缴纳？请书面确认缴纳城市和基数。");

    final String key;
    final String label;
    final String ask;
    Term(String key, String label, String ask) {
        this.key = key;
        this.label = label;
        this.ask = ask;
    }

    boolean money() { return this == SALARY || this == DAILY; }
}
