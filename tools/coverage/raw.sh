#!/bin/sh
pick() { python3 -c '
import sys,json
try: d=json.load(sys.stdin)
except Exception as e: print("  none"); sys.exit()
if isinstance(d,dict): print(" ",d); sys.exit()
for p in d[:7]:
  ks=[(k.get("keyword"),k.get("type")) for k in p.get("keywords",[])][:5]
  print(" ",p["_id"], ks, p.get("categories",[])[:3], "SEX" if p.get("sex") else "")
'; }
for x in "de anziehen" "de bestellen" "de tragen" "de fahren" "de essen" "de öffnen" "de schreiben" "de nehmen" "de aufstehen" "de schön" "de müde" "de gehen" "de kaufen" "de Tisch" "fa پوشیدن" "fa خوردن" "fa رفتن" "fa زیبا" "fa خریدن" "fa نوشتن" "fa رانندگی کردن" "fa سفارش دادن" "fa باز کردن" "en order" "en put on" "en wear" "en eat"; do
  l=${x%% *}; w=${x#* }
  q=$(python3 -c 'import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1]))' "$w")
  echo "### $l $w"
  curl -s -m 20 "https://api.arasaac.org/api/pictograms/$l/search/$q" | pick
done
echo "### fa.wiktionary پوشیدن"
curl -s -m 20 "https://fa.wiktionary.org/w/index.php?title=%D9%BE%D9%88%D8%B4%DB%8C%D8%AF%D9%86&action=raw" | head -c 1500; echo
echo "### fa.wikipedia summary پوشیدن"
curl -s -m 20 "https://fa.wikipedia.org/api/rest_v1/page/summary/%D9%BE%D9%88%D8%B4%DB%8C%D8%AF%D9%86" | head -c 600; echo
