#!/usr/bin/env bash
# Runs the pure-Java unit tests (no Android SDK, no network). Exit code != 0 on failure.
set -euo pipefail
export LC_ALL=C.UTF-8
cd "$(dirname "$0")/.."
OUT="$(mktemp -d)"
S=app/src/main/java/io/github/samaliyan/trilingo
# Regular expressions Android 8's engine (ICU) refuses, though Java takes them: \p{IsLatin}, \p{InGreek},
# \p{javaLowerCase} … (a PatternSyntaxException when the class loads). Unicode categories (\p{L}, \p{Lu}) are fine.
if grep -nE '\\\\p\{(Is|In|java)[A-Za-z]' "$S"/*.java; then
  echo "FAIL: a regular expression class Android 8 does not know (see above)"; exit 1
fi
# all plain-Java classes of the app (those that use nothing from Android)
javac -encoding UTF-8 -Xlint:all -Werror -d "$OUT" $(grep -L -e "^import android" -e "^import com.google" "$S"/*.java) \
  tests/java/io/github/samaliyan/trilingo/CoreTest.java tests/java/io/github/samaliyan/trilingo/VerbTest.java tests/java/io/github/samaliyan/trilingo/WordsTest.java \
  tests/java/io/github/samaliyan/trilingo/GrammarTest.java tests/java/io/github/samaliyan/trilingo/PlacementTest.java tests/java/io/github/samaliyan/trilingo/PracticeDataTest.java tests/java/io/github/samaliyan/trilingo/LearnTest.java \
  tests/java/io/github/samaliyan/trilingo/StudyTest.java tests/java/io/github/samaliyan/trilingo/ResolveTest.java tests/java/io/github/samaliyan/trilingo/OfflineAnswerTest.java \
  tests/java/io/github/samaliyan/trilingo/GrammarExtrasTest.java tests/java/io/github/samaliyan/trilingo/LiveAuditTest.java \
  tests/java/io/github/samaliyan/trilingo/WordFamilyTest.java tests/java/io/github/samaliyan/trilingo/FeatureTest.java \
  tests/java/io/github/samaliyan/trilingo/VerbAuditTest.java \
  tests/java/io/github/samaliyan/trilingo/DataSafetyTest.java \
  tests/java/io/github/samaliyan/trilingo/RestoreTest.java tests/java/io/github/samaliyan/trilingo/UpdateRulesTest.java tests/java/io/github/samaliyan/trilingo/SourcesTest.java tests/java/io/github/samaliyan/trilingo/OnPhoneTest.java \
  tests/java/io/github/samaliyan/trilingo/ReviewPlanTest.java \
  tests/java/io/github/samaliyan/trilingo/SpeechRetryTest.java \
  tests/java/io/github/samaliyan/trilingo/SmallFixTest.java \
  tests/java/io/github/samaliyan/trilingo/ShadowingReadingsTest.java \
  tests/java/io/github/samaliyan/trilingo/EngineFixTest.java \
  tests/java/io/github/samaliyan/trilingo/WordImportTest.java \
  tests/java/io/github/samaliyan/trilingo/WritingTest.java \
  tests/java/io/github/samaliyan/trilingo/WritingFoundTest.java \
  tests/java/io/github/samaliyan/trilingo/LetterTest.java \
  tests/java/io/github/samaliyan/trilingo/DialogueTest.java \
  tests/java/io/github/samaliyan/trilingo/SoundsTest.java \
  tests/java/io/github/samaliyan/trilingo/PerfTest.java \
  tests/java/io/github/samaliyan/trilingo/DataLoadFixTest.java \
  tests/java/io/github/samaliyan/trilingo/MeaningFixTest.java \
  tests/java/io/github/samaliyan/trilingo/LearnFixTest.java \
  tests/java/io/github/samaliyan/trilingo/CheckFixTest.java \
  tests/java/io/github/samaliyan/trilingo/SentenceRulesTest.java \
  tests/java/io/github/samaliyan/trilingo/ReviewExampleTest.java \
  tests/java/io/github/samaliyan/trilingo/ReadAloudTest.java \
  tests/java/io/github/samaliyan/trilingo/GrammarLearnTest.java \
  tests/java/io/github/samaliyan/trilingo/SpeakDrillTest.java \
  tests/java/io/github/samaliyan/trilingo/LearnExtrasTest.java \
  tests/java/io/github/samaliyan/trilingo/ReviewLearnTest.java \
  tests/java/io/github/samaliyan/trilingo/ClassBookTest.java \
  tests/java/io/github/samaliyan/trilingo/GrammarClassTest.java \
  tests/java/io/github/samaliyan/trilingo/GrammarMoreTest.java \
  tests/java/io/github/samaliyan/trilingo/ClassPlanTest.java \
  tests/java/io/github/samaliyan/trilingo/ClassIntegrationTest.java \
  tests/java/io/github/samaliyan/trilingo/ReasonFixTest.java \
  tests/java/io/github/samaliyan/trilingo/QuestionReasonTest.java \
  tests/java/io/github/samaliyan/trilingo/SameLettersTest.java \
  tests/java/io/github/samaliyan/trilingo/StageOneTest.java \
  tests/java/io/github/samaliyan/trilingo/LearnPathTest.java \
  tests/java/io/github/samaliyan/trilingo/PersianTextTest.java \
  tests/java/io/github/samaliyan/trilingo/DialogueMistakesTest.java \
  tests/java/io/github/samaliyan/trilingo/ScanSentenceTest.java \
  tests/java/io/github/samaliyan/trilingo/VerbGapTest.java \
  tests/java/io/github/samaliyan/trilingo/GrammarSoundsTest.java \
  tests/java/io/github/samaliyan/trilingo/GrammarGapsATest.java \
  tests/java/io/github/samaliyan/trilingo/GrammarGapsBTest.java \
  tests/java/io/github/samaliyan/trilingo/PictureMemoryTest.java \
  tests/java/io/github/samaliyan/trilingo/OnlineAnswerTest.java \
  tests/java/io/github/samaliyan/trilingo/PictureFilesTest.java \
  tests/java/io/github/samaliyan/trilingo/DictDataTest.java \
  tests/java/io/github/samaliyan/trilingo/UxTest.java \
  tests/java/io/github/samaliyan/trilingo/ReviewFairTest.java
java -Dstdout.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.CoreTest
java -Dstdout.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.VerbTest
java -Dstdout.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.WordsTest
java -Dstdout.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.GrammarTest
java -Dstdout.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.PracticeDataTest
java -Dstdout.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.PlacementTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.LearnTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.StudyTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ResolveTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.OfflineAnswerTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.GrammarExtrasTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.LiveAuditTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.WordFamilyTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.FeatureTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.VerbAuditTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.DataSafetyTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.RestoreTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.UpdateRulesTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.SourcesTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.OnPhoneTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ReviewPlanTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.SpeechRetryTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.SmallFixTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ShadowingReadingsTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.EngineFixTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.WordImportTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.WritingTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.WritingFoundTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.LetterTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.DialogueTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.SoundsTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.PerfTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.DataLoadFixTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.MeaningFixTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.LearnFixTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.CheckFixTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.SentenceRulesTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ReviewExampleTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ReadAloudTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.GrammarLearnTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.SpeakDrillTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.LearnExtrasTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ReviewLearnTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ClassBookTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.GrammarClassTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.GrammarMoreTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ClassPlanTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ClassIntegrationTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ReasonFixTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.QuestionReasonTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.SameLettersTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.StageOneTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.LearnPathTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.PersianTextTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.DialogueMistakesTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ScanSentenceTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.VerbGapTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.GrammarSoundsTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.GrammarGapsATest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.GrammarGapsBTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.PictureMemoryTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.OnlineAnswerTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.PictureFilesTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.DictDataTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.UxTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ReviewFairTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.WordOrderTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.DictationTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.ShadowingHeardTest
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.PluralDrillTest
