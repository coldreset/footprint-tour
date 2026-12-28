# -*- coding: utf-8 -*-
"""Build offline city/country tables from GeoNames countryInfo.txt and cities1000.txt.

GeoNames data is licensed CC BY 4.0 (https://www.geonames.org/). Run at build
time only; the Android app never contacts GeoNames or any other server.
The app localizes at runtime: cities.tsv keeps the English/romanized name in
column 2 and appends the Simplified Chinese name (or an empty field) in column 9;
countries.tsv keeps the Chinese name in column 2, continent in column 3,
and appends the English name in column 4. The original eight city columns are
unchanged so the population-descending order stays stable. Column 10 stores
compact pinyin and pinyin initials for Chinese names (search-only; no new names).
Usage: python tools/build_assets.py [data-dir] [assets-dir]
Dependencies (install into tools-data/pylibs): zhconv, pypinyin.
"""
import json
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
sys.path.insert(0, os.path.join(os.path.dirname(ROOT), "tools-data", "pylibs"))
from zhconv import convert  # type: ignore
from pypinyin import pinyin, Style  # type: ignore

DATA = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else os.path.join(os.path.dirname(ROOT), "tools-data")
ASSETS = os.path.abspath(sys.argv[2]) if len(sys.argv) > 2 else os.path.join(ROOT, "assets")
os.makedirs(ASSETS, exist_ok=True)

CONTINENTS = {"AS": 0, "EU": 1, "AF": 2, "NA": 3, "SA": 4, "OC": 5, "AN": 6}
HAN = re.compile(r"[\u3400-\u4dbf\u9fff\uf900-\ufaff]") if False else re.compile(r"[\u3400-\u4dbf\u4e00-\u9fff\uf900-\ufaff]")
LATIN = re.compile(r"^[A-Za-z\u00c0-\u024f][A-Za-z\u00c0-\u024f .'\-()]{1,30}$")
SUFFIXES = ("市", "县", "区", "镇", "乡", "街道")

# Familiar former names and short forms are search-only; they never replace the display name.
EXTRA_ZH_ALIASES = {
    "北京": ["北平", "燕京", "Peking"],
    "上海": ["沪", "申城"],
    "广州": ["羊城", "Canton"],
    "深圳": ["鹏城"],
    "成都": ["蓉城"],
    "重庆": ["渝", "山城"],
    "南京": ["金陵", "宁"],
    "杭州": ["临安", "余杭"],
    "西安": ["长安"],
    "天津": ["津门", "津沽"],
    "武汉": ["江城"],
    "哈尔滨": ["冰城", "Harbin"],
    "香港": ["东方之珠", "Hong Kong"],
    "澳门": ["Macao", "Macau"],
    "台北": ["Taipei"],
    "东京": ["Tokyo"],
    "首尔": ["汉城", "Seoul"],
    "纽约": ["New York", "NYC"],
    "巴黎": ["Paris"],
    "伦敦": ["London"],
    "莫斯科": ["Moscow"],
    "罗马": ["Rome"],
    "悉尼": ["雪梨", "Sydney"],
}


def pinyin_search(text):
    """Compact full pinyin plus initials for Chinese search; never used as display text."""
    if not text or not HAN.search(text):
        return ""
    try:
        syllables = []
        for item in pinyin(text, style=Style.NORMAL, heteronym=False):
            token = item[0].lower() if item else ""
            token = re.sub(r"[^a-z]", "", token)
            if token:
                syllables.append(token)
        if not syllables:
            return ""
        return "".join(syllables) + " " + "".join(s[0] for s in syllables)
    except Exception:
        return ""

# Well-known names where GeoNames' first Chinese alternate is an older or
# non-mainland rendering. The value is (preferred display, extra search aliases).
ZH_OVERRIDES = {
    ("lagos", "NG"): ("拉各斯", ["拉哥斯"]),
    ("macau", "MO"): ("澳门", ["澳门", "Macau", "Macao"]),
    ("macao", "MO"): ("澳门", ["澳门", "Macau", "Macao"]),
    ("rome", "IT"): ("罗马", ["罗马市"]),
    ("florence", "IT"): ("佛罗伦萨", ["佛罗伦斯", "翡冷翠"]),
    ("new york city", "US"): ("纽约", ["纽约市", "New York"]),
    ("sydney", "AU"): ("悉尼", ["雪梨"]),
    ("auckland", "NZ"): ("奥克兰", []),
    ("the hague", "NL"): ("海牙", []),
    ("munich", "DE"): ("慕尼黑", []),
    ("moscow", "RU"): ("莫斯科", []),
    ("ahmedabad", "IN"): ("艾哈迈达巴德", ["阿姆达巴德", "阿美德巴德"]),
    ("abidjan", "CI"): ("阿比让", ["阿必仁"]),
    ("giza", "EG"): ("吉萨", ["Gizeh"]),
    ("ürümqi", "CN"): ("乌鲁木齐", ["乌鲁木齐市", "乌市", "迪化", "Urumqi", "Ürümqi"]),
    ("ueruemqi", "CN"): ("乌鲁木齐", ["乌鲁木齐市", "乌市", "迪化", "Urumqi", "Ürümqi"]),
    ("bao'an", "CN"): ("宝安", ["宝安区", "Baoan"]),
    ("changshu", "CN"): ("常熟", ["常熟市"]),
    ("luohu district", "CN"): ("罗湖", ["罗湖区"]),
    ("luohu", "CN"): ("罗湖", ["罗湖区"]),
    ("manzhouli", "CN"): ("满洲里", ["满洲里市"]),
    ("erenhot", "CN"): ("二连浩特", ["二连浩特市"]),
    ("aksu", "CN"): ("阿克苏", ["阿克苏市"]),
    ("altay", "CN"): ("阿勒泰", ["阿勒泰市"]),
    ("hotan", "CN"): ("和田", ["和田市"]),
    ("karamay", "CN"): ("克拉玛依", ["克拉玛依市"]),
    ("dubai", "AE"): ("迪拜", ["杜拜"]),
    ("seoul", "KR"): ("首尔", ["汉城", "漢城"]),
    ("busan", "KR"): ("釜山", []),
    ("incheon", "KR"): ("仁川", []),
    ("tokyo", "JP"): ("东京", ["东京都", "東京"]),
    ("osaka", "JP"): ("大阪", ["大阪市"]),
    ("kyoto", "JP"): ("京都", ["京都市"]),
    ("nagoya", "JP"): ("名古屋", ["名古屋市"]),
    ("sapporo", "JP"): ("札幌", ["札幌市"]),
    ("fukuoka", "JP"): ("福冈", ["福崗"]),
    ("yokohama", "JP"): ("横滨", ["橫濱"]),
    ("kobe", "JP"): ("神户", []),
    ("hiroshima", "JP"): ("广岛", []),
    ("naha", "JP"): ("那霸", []),
    ("taipei", "TW"): ("台北", ["台北市", "臺北"]),
    ("kaohsiung", "TW"): ("高雄", ["高雄市"]),
    ("taichung", "TW"): ("台中", ["臺中"]),
    ("tainan", "TW"): ("台南", ["臺南"]),
    ("hong kong", "HK"): ("香港", ["香港特别行政区"]),
    ("hanoi", "VN"): ("河内", []),
    ("ho chi minh city", "VN"): ("胡志明市", ["胡志明", "西贡", "西貢"]),
    ("phnom penh", "KH"): ("金边", []),
    ("bangkok", "TH"): ("曼谷", []),
    ("chiang mai", "TH"): ("清迈", []),
    ("phuket", "TH"): ("普吉", ["普吉岛"]),
    ("pattaya", "TH"): ("芭堤雅", ["芭提雅"]),
    ("kuala lumpur", "MY"): ("吉隆坡", []),
    ("jakarta", "ID"): ("雅加达", []),
    ("bali", "ID"): ("巴厘", ["巴厘岛"]),
    ("manila", "PH"): ("马尼拉", []),
    ("delhi", "IN"): ("德里", ["新德里"]),
    ("new delhi", "IN"): ("新德里", ["德里"]),
    ("mumbai", "IN"): ("孟买", ["孟買"]),
    ("kolkata", "IN"): ("加尔各答", ["加爾各答"]),
    ("chennai", "IN"): ("金奈", ["马德拉斯"]),
    ("bengaluru", "IN"): ("班加罗尔", ["班加羅爾"]),
    ("bangalore", "IN"): ("班加罗尔", ["班加羅爾"]),
    ("dhaka", "BD"): ("达卡", []),
    ("karachi", "PK"): ("卡拉奇", []),
    ("lahore", "PK"): ("拉合尔", []),
    ("islamabad", "PK"): ("伊斯兰堡", []),
    ("tehran", "IR"): ("德黑兰", []),
    ("baghdad", "IQ"): ("巴格达", []),
    ("riyadh", "SA"): ("利雅得", []),
    ("jeddah", "SA"): ("吉达", []),
    ("doha", "QA"): ("多哈", []),
    ("kuwait city", "KW"): ("科威特城", []),
    ("jerusalem", "IL"): ("耶路撒冷", []),
    ("tel aviv", "IL"): ("特拉维夫", []),
    ("istanbul", "TR"): ("伊斯坦布尔", ["伊斯坦堡"]),
    ("ankara", "TR"): ("安卡拉", []),
    ("cairo", "EG"): ("开罗", []),
    ("alexandria", "EG"): ("亚历山大", ["亚历山大港"]),
    ("casablanca", "MA"): ("卡萨布兰卡", ["达尔贝达"]),
    ("marrakesh", "MA"): ("马拉喀什", ["马拉柯什"]),
    ("tunis", "TN"): ("突尼斯", ["突尼斯市"]),
    ("addis ababa", "ET"): ("亚的斯亚贝巴", []),
    ("nairobi", "KE"): ("内罗毕", []),
    ("kinshasa", "CD"): ("金沙萨", ["金夏沙"]),
    ("johannesburg", "ZA"): ("约翰内斯堡", ["约翰尼斯堡"]),
    ("cape town", "ZA"): ("开普敦", ["開普敦"]),
    ("durban", "ZA"): ("德班", []),
    ("pretoria", "ZA"): ("比勒陀利亚", ["普利托利亚"]),
    ("accra", "GH"): ("阿克拉", []),
    ("dakar", "SN"): ("达喀尔", []),
    ("abuja", "NG"): ("阿布贾", []),
    ("dar es salaam", "TZ"): ("达累斯萨拉姆", []),
    ("london", "GB"): ("伦敦", ["倫敦"]),
    ("manchester", "GB"): ("曼彻斯特", []),
    ("edinburgh", "GB"): ("爱丁堡", []),
    ("glasgow", "GB"): ("格拉斯哥", []),
    ("liverpool", "GB"): ("利物浦", []),
    ("oxford", "GB"): ("牛津", []),
    ("cambridge", "GB"): ("剑桥", []),
    ("dublin", "IE"): ("都柏林", []),
    ("paris", "FR"): ("巴黎", []),
    ("lyon", "FR"): ("里昂", []),
    ("marseille", "FR"): ("马赛", []),
    ("nice", "FR"): ("尼斯", []),
    ("berlin", "DE"): ("柏林", []),
    ("hamburg", "DE"): ("汉堡", []),
    ("frankfurt am main", "DE"): ("法兰克福", ["法兰克福市"]),
    ("frankfurt", "DE"): ("法兰克福", ["法兰克福市"]),
    ("cologne", "DE"): ("科隆", []),
    ("stuttgart", "DE"): ("斯图加特", []),
    ("dusseldorf", "DE"): ("杜塞尔多夫", []),
    ("madrid", "ES"): ("马德里", ["馬德里"]),
    ("barcelona", "ES"): ("巴塞罗那", ["巴塞隆拿"]),
    ("seville", "ES"): ("塞维利亚", []),
    ("valencia", "ES"): ("瓦伦西亚", ["巴伦西亚"]),
    ("lisbon", "PT"): ("里斯本", [" Lisboa"]),
    ("rome", "VA"): ("梵蒂冈", []),
    ("milan", "IT"): ("米兰", []),
    ("venice", "IT"): ("威尼斯", []),
    ("naples", "IT"): ("那不勒斯", ["拿坡里"]),
    ("turin", "IT"): ("都灵", []),
    ("amsterdam", "NL"): ("阿姆斯特丹", []),
    ("rotterdam", "NL"): ("鹿特丹", []),
    ("brussels", "BE"): ("布鲁塞尔", []),
    ("vienna", "AT"): ("维也纳", []),
    ("zurich", "CH"): ("苏黎世", []),
    ("geneva", "CH"): ("日内瓦", []),
    ("bern", "CH"): ("伯尔尼", []),
    ("stockholm", "SE"): ("斯德哥尔摩", []),
    ("oslo", "NO"): ("奥斯陆", []),
    ("copenhagen", "DK"): ("哥本哈根", []),
    ("helsinki", "FI"): ("赫尔辛基", []),
    ("reykjavik", "IS"): ("雷克雅未克", []),
    ("warsaw", "PL"): ("华沙", []),
    ("prague", "CZ"): ("布拉格", []),
    ("budapest", "HU"): ("布达佩斯", []),
    ("athens", "GR"): ("雅典", []),
    ("santorini", "GR"): ("圣托里尼", []),
    ("bucharest", "RO"): ("布加勒斯特", []),
    ("kyiv", "UA"): ("基辅", ["基輔", "基辅市"]),
    ("kiev", "UA"): ("基辅", ["基輔"]),
    ("minsk", "BY"): ("明斯克", []),
    ("belgrade", "RS"): ("贝尔格莱德", []),
    ("zagreb", "HR"): ("萨格勒布", []),
    ("sofia", "BG"): ("索非亚", ["索菲亚"]),
    ("st petersburg", "RU"): ("圣彼得堡", ["聖彼得堡"]),
    ("saint petersburg", "RU"): ("圣彼得堡", ["聖彼得堡"]),
    ("vladivostok", "RU"): ("符拉迪沃斯托克", ["海参崴", "海參崴"]),
    ("toronto", "CA"): ("多伦多", []),
    ("vancouver", "CA"): ("温哥华", []),
    ("montreal", "CA"): ("蒙特利尔", ["满地可"]),
    ("ottawa", "CA"): ("渥太华", []),
    ("calgary", "CA"): ("卡尔加里", []),
    ("los angeles", "US"): ("洛杉矶", ["羅省"]),
    ("san francisco", "US"): ("旧金山", ["三藩市", "圣弗朗西斯科"]),
    ("washington", "US"): ("华盛顿", ["华盛顿哥伦比亚特区", "華府"]),
    ("washington, d.c.", "US"): ("华盛顿", ["华盛顿哥伦比亚特区", "華府"]),
    ("new york", "US"): ("纽约", ["纽约市", "New York"]),
    ("chicago", "US"): ("芝加哥", []),
    ("boston", "US"): ("波士顿", []),
    ("seattle", "US"): ("西雅图", []),
    ("miami", "US"): ("迈阿密", []),
    ("las vegas", "US"): ("拉斯维加斯", []),
    ("orlando", "US"): ("奥兰多", []),
    ("houston", "US"): ("休斯敦", ["休斯顿"]),
    ("dallas", "US"): ("达拉斯", []),
    ("atlanta", "US"): ("亚特兰大", []),
    ("denver", "US"): ("丹佛", []),
    ("philadelphia", "US"): ("费城", ["费拉德尔菲亚"]),
    ("san diego", "US"): ("圣迭戈", ["圣地亚哥"]),
    ("phoenix", "US"): ("菲尼克斯", ["凤凰城"]),
    ("detroit", "US"): ("底特律", []),
    ("honolulu", "US"): ("檀香山", ["火奴鲁鲁"]),
    ("mexico city", "MX"): ("墨西哥城", []),
    ("cancun", "MX"): ("坎昆", []),
    ("guadalajara", "MX"): ("瓜达拉哈拉", []),
    ("havana", "CU"): ("哈瓦那", []),
    ("panama city", "PA"): ("巴拿马城", []),
    ("san jose", "CR"): ("圣何塞", []),
    ("kingston", "JM"): ("金斯敦", []),
    ("santo domingo", "DO"): ("圣多明各", []),
    ("sao paulo", "BR"): ("圣保罗", []),
    ("rio de janeiro", "BR"): ("里约热内卢", ["里約熱內盧"]),
    ("brasilia", "BR"): ("巴西利亚", []),
    ("buenos aires", "AR"): ("布宜诺斯艾利斯", []),
    ("santiago", "CL"): ("圣地亚哥", []),
    ("lima", "PE"): ("利马", []),
    ("bogota", "CO"): ("波哥大", []),
    ("caracas", "VE"): ("加拉加斯", []),
    ("quito", "EC"): ("基多", []),
    ("montevideo", "UY"): ("蒙得维的亚", []),
    ("la paz", "BO"): ("拉巴斯", []),
    ("sydney", "AU"): ("悉尼", ["雪梨"]),
    ("melbourne", "AU"): ("墨尔本", []),
    ("brisbane", "AU"): ("布里斯班", []),
    ("perth", "AU"): ("珀斯", []),
    ("adelaide", "AU"): ("阿德莱德", []),
    ("canberra", "AU"): ("堪培拉", []),
    ("gold coast", "AU"): ("黄金海岸", ["黃金海岸"]),
    ("auckland", "NZ"): ("奥克兰", []),
    ("wellington", "NZ"): ("惠灵顿", []),
    ("christchurch", "NZ"): ("克赖斯特彻奇", ["基督城"]),
    ("queenstown", "NZ"): ("皇后镇", ["皇后鎮"]),
    ("suva", "FJ"): ("苏瓦", []),
}


def clean(s):
    return re.sub(r"\s+", " ", (s or "").replace("\t", " ").strip())


def zh_key(value):
    return value.replace(" ", "").replace("·", "").replace("•", "")


def simplify(s):
    # GeoNames' Chinese alternates mix simplified, traditional and Japanese
    # shinjitai forms. zhconv handles the first two; map common shinjitai here.
    s = str(s).strip()
    jp = str.maketrans("徳恵竜郷渓営鶏楡満仏広沢浜県駅鉄塩姫蔵豊黒斉齢戸瀬児宮島栄価楽売読図団変戦残検験権気関辺弁戯芸応実宝発廃険桜総経続薬参双麦斎暦歴麺",
                       "德惠龙乡溪营鸡榆满佛广泽滨县驿铁盐姬藏丰黑齐龄户濑儿宫岛荣价乐卖读图团变战残检验权气关边辨戏艺应实宝发废险樱总经续药参双麦斋历历面")
    return convert(s.translate(jp), "zh-cn")


def pinyin_match(z, target):
    """True when at least one reading of each character can spell target."""
    targets = [target]
    if target.endswith("shi") and len(target) > 3:
        targets.append(target[:-3])
    variants = [z]
    for suffix in ("市", "县", "区", "镇", "乡", "街道"):
        if z.endswith(suffix) and len(z) > len(suffix) + 1:
            variants.append(z[:-len(suffix)])
    for name in variants:
        choices = []
        for readings in pinyin(name, style=Style.NORMAL, heteronym=True):
            out = []
            for r in readings:
                r = r.lower().replace("ü", "v")
                if r not in out:
                    out.append(r)
            choices.append(out)
        for want in targets:
            prefixes = {""}
            for opts in choices:
                prefixes = {p + r for p in prefixes for r in opts if want.startswith(p + r)}
                if not prefixes:
                    break
            if want in prefixes:
                return True
    return False


def choose_zh(candidates, ascii_name, is_cn):
    if not candidates:
        return ""
    converted = []
    seen = set()
    for c in candidates:
        z = simplify(c)
        key = zh_key(z)
        if key and key not in seen:
            seen.add(key)
            converted.append(z)
    if is_cn:
        target = re.sub(r"[^a-z]", "", ascii_name.lower().replace("ü", "v"))
        matched = [z for z in converted if pinyin_match(z, target)]
        if matched:
            z = min(matched, key=lambda c: (len(c), c.endswith(SUFFIXES)))
            if z.endswith("市") and len(z) > 2 and pinyin_match(z[:-1], target):
                z = z[:-1]
            return z

    def score(item):
        idx, c = item
        pure = len(HAN.findall(c)) == len(c)
        has_suffix = c.endswith(SUFFIXES)
        n = len(c)
        return (0 if pure else 1, 1 if has_suffix else 0, abs(n - (2 if is_cn else 3)), n, idx)

    return min(enumerate(converted), key=score)[1]


# ---- Countries: ISO alpha-2 -> Simplified Chinese label and continent ----------------
raw_zh = json.load(open(os.path.join(DATA, "countries.zh.json"), encoding="utf-8"))
if isinstance(raw_zh, dict) and isinstance(raw_zh.get("countries"), dict):
    raw_zh = raw_zh["countries"]
zh_by_cc = {str(k).upper(): simplify(str(v)) for k, v in raw_zh.items() if str(k).upper() != "LOCALE"}
for k, v in {"XK": "科索沃", "TW": "中国台湾", "HK": "中国香港", "MO": "中国澳门"}.items():
    zh_by_cc.setdefault(k, v)
countries = {}
with open(os.path.join(DATA, "countryInfo.txt"), encoding="utf-8") as fh:
    for line in fh:
        if not line.strip() or line.startswith("#"):
            continue
        p = line.rstrip("\n").split("\t")
        if len(p) < 9:
            continue
        cc = p[0].upper()
        cont = p[8].upper()
        countries[cc] = (zh_by_cc.get(cc, ""), CONTINENTS.get(cont, 6), cont, p[4] or cc)

# ---- Cities -------------------------------------------------------------------------
cities = []
with open(os.path.join(DATA, "cities1000.txt"), encoding="utf-8") as fh:
    for line in fh:
        p = line.rstrip("\n").split("\t")
        if len(p) < 19 or not p[0].isdigit():
            continue
        try:
            lat = float(p[4]); lng = float(p[5]); pop = int(p[14] or 0)
        except ValueError:
            continue
        if not (-90 <= lat <= 90 and -180 <= lng <= 180):
            continue
        cc = p[8].upper()
        main_name = clean(p[1]) or clean(p[2])
        ascii_name = clean(p[2]) or main_name
        raw_alts = [clean(x) for x in p[3].split(",") if clean(x)]

        def bare(x):
            return clean(re.sub(r"\s*\([^)]*\)", "", x))

        han_raw = []
        han_seen = set()
        for alt in raw_alts:
            b = bare(alt)
            if not HAN.search(b) or len(b) > 24:
                continue
            z = simplify(b)
            key = zh_key(z)
            if key and key not in han_seen:
                han_seen.add(key); han_raw.append(z)
        display_zh = choose_zh(han_raw, ascii_name, cc == "CN")
        override = ZH_OVERRIDES.get((main_name.lower(), cc)) or ZH_OVERRIDES.get((ascii_name.lower(), cc))
        if override:
            display_zh = override[0]
        elif cc == "CN" and display_zh.endswith("市") and len(display_zh) > 2:
            display_zh = display_zh[:-1]
        display = display_zh or ascii_name or main_name or p[0]
        alias_list = []
        alias_seen = set()

        def add_alias(s):
            s = clean(s)
            if not s or len(s) > 32:
                return
            key = zh_key(s.lower()) if HAN.search(s) else s.lower()
            if key and key not in alias_seen:
                alias_seen.add(key); alias_list.append(s)

        for extra in EXTRA_ZH_ALIASES.get(display_zh, ()):
            add_alias(extra)
        if override:
            add_alias(override[0])
            for a in override[1]:
                add_alias(a)
        for z in han_raw:
            add_alias(z)
            if z.endswith(SUFFIXES) and len(z) >= 3 and len(HAN.findall(z)) == len(z):
                add_alias(z[:-1])
        latin_added = 0
        for alt in raw_alts:
            b = bare(alt)
            if HAN.search(b) or not LATIN.match(b):
                continue
            if b.lower() in (main_name.lower(), ascii_name.lower()):
                continue
            add_alias(b)
            latin_added += 1
            if latin_added >= 6:
                break
        _, _, cont_code, _ = countries.get(cc, (cc, 6, "AN", ""))
        cities.append((display, ascii_name, "|".join(alias_list), cc, cont_code, lat, lng, pop, bool(display_zh), pinyin_search(display_zh)))

cities.sort(key=lambda c: (-c[7], c[0].lower(), c[5], c[6]))


def write_tsv(name, lines):
    path = os.path.join(ASSETS, name)
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        for fields in lines:
            # Keep optional trailing search fields absent instead of emitting
            # trailing tabs for the many non-Chinese rows.
            fh.write("\t".join(str(x) for x in fields).rstrip("\t") + "\n")
    return path


write_tsv("countries.tsv", [(cc, countries[cc][0], countries[cc][2], countries[cc][3]) for cc in sorted(countries)])
city_lines = []
for display, ascii_name, aliases, cc, cont_code, lat, lng, pop, is_zh, py_search in cities:
    assert all("\t" not in str(x) and "\n" not in str(x) for x in (display, ascii_name, aliases))
    zh_name = display if is_zh else ""
    assert "\t" not in zh_name and "\n" not in zh_name
    city_lines.append((display, ascii_name, aliases, cc, cont_code, f"{lat:.6f}", f"{lng:.6f}", pop, zh_name, py_search))
path = write_tsv("cities.tsv", city_lines)

summary = {
    "cities": len(cities), "named_zh": sum(1 for c in cities if c[8]),
    "cn": sum(1 for c in cities if c[3] == "CN"),
    "cn_named": sum(1 for c in cities if c[3] == "CN" and c[8]),
    "countries": len(countries),
    "continents": {k: sum(1 for c in cities if c[4] == k) for k in CONTINENTS},
}
print(json.dumps(summary, ensure_ascii=False))
print("cities.tsv bytes", os.path.getsize(path))
print("Top 40 China:")
shown = 0
for c in cities:
    if c[3] == "CN":
        print("  ", c[0], "|", c[1], "| pop", c[7], "| aliases", c[2][:42])
        shown += 1
        if shown >= 40:
            break
print("Global top 100:")
for c in cities[:100]:
    print("  ", c[0], "|", c[1], "|", c[3], "| pop", c[7])
print("Unnamed CN examples:", [c[1] for c in cities if c[3] == "CN" and not c[8]][:25])
