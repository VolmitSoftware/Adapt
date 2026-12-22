package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneEffects;
import art.arcane.adapt.content.golem.GolemRuneLayout;
import art.arcane.adapt.content.golem.GolemRuneType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


final class RuneLore {
  private static final String ARROW = " → ";

  private RuneLore() {
  }

  static List<String> describe(GolemRunicAugments.Config config, GolemRune rune, GolemMastery.Perks perks) {
    List<String> lines = new ArrayList<>(5);
    effective(lines, rune, perks);
    for (Line line : totals(config, new ActiveRunes(List.of(rune), perks.tierUp(), perks.tierThreeBoost(), config.stackFalloff), rune.aspect())) {
      lines.add(line.render());
    }
    return List.copyOf(lines);
  }

  static List<String> slotted(GolemRunicAugments.Config config, List<GolemRune> runes, GolemRuneLayout layout, int slot, GolemMastery.Perks perks) {
    List<GolemRune> active = new ArrayList<>(runes.size());
    int index = -1;
    for (int position = 0; position < runes.size(); position++) {
      if (layout.status(runes, position) == GolemRuneLayout.Status.ACTIVE) {
        if (position == slot) {
          index = active.size();
        }
        active.add(runes.get(position));
      }
    }
    return index < 0 ? List.of() : stack(config, active, index, perks);
  }

  static List<String> stack(GolemRunicAugments.Config config, List<GolemRune> active, int index, GolemMastery.Perks perks) {
    GolemRune rune = active.get(index);
    ActiveRunes runes = new ActiveRunes(active, perks.tierUp(), perks.tierThreeBoost(), config.stackFalloff);
    int copies = runes.copies(rune.aspect());
    List<String> lines = new ArrayList<>(12);
    effective(lines, rune, perks);
    if (copies > 1) {
      lines.add(Text.key("adapt.golemancy.gui.rune_share").withMarkup("value", number(runes.weight(ActiveRunes.rank(active, index)) * 100D)).resolve());
      lines.add(TextFormat.LIGHT_PURPLE + Text.key("adapt.golemancy.gui.rune_total").with("aspect", rune.aspect().displayName())
          .withMarkup("count", String.valueOf(copies)).resolve());
    }
    List<Line> now = totals(config, runes, rune.aspect());
    for (Line line : now) {
      lines.add(line.render());
    }
    List<String> gains = gains(now, totals(config, runes.with(rune), rune.aspect()));
    if (!gains.isEmpty()) {
      lines.add(TextFormat.LIGHT_PURPLE + Text.key("adapt.golemancy.gui.rune_next").withMarkup("tier", String.valueOf(rune.tier())).resolve());
      lines.addAll(gains);
    }
    return List.copyOf(lines);
  }

  private static void effective(List<String> lines, GolemRune rune, GolemMastery.Perks perks) {
    if (perks.tierUp()) {
      GolemRuneEffects.Tier tier = GolemRuneEffects.effectiveTier(rune.aspect(), rune.tier(), true, perks.tierThreeBoost());
      lines.add(Text.key("adapt.golemancy.help.rune.effective").withMarkup("tier", String.valueOf(tier.tier())).withMarkup("value", number(tier.multiplier())).resolve());
    }
  }

  private static List<Line> totals(GolemRunicAugments.Config config, ActiveRunes active, GolemRuneType aspect) {
    GolemRuneEffects effects = GolemRunicAugments.runeEffects(config, active);
    List<Line> lines = new ArrayList<>(3);
    switch (aspect) {
      case SWIFTNESS -> {
        add(lines, Text.key("adapt.golemancy.help.rune.speed"), active.value(config.swiftnessSpeedByTier, GolemRuneType.SWIFTNESS) * 100D);
        add(lines, Text.key("adapt.golemancy.help.rune.work"), (1D - GolemRunicAugments.runeWorkInterval(config, active)) * 100D);
      }
      case MIGHT -> {
        add(lines, Text.key("adapt.golemancy.help.rune.carry"), GolemRunicAugments.runeCarry(config, active).bonusFraction() * 100D);
        add(lines, Text.key("adapt.golemancy.help.rune.attack"), active.value(config.mightAttackByTier, GolemRuneType.MIGHT));
      }
      case EMBER -> {
        add(lines, Text.key("adapt.golemancy.help.rune.ignite"), active.count(config.emberIgniteSecondsByTier, GolemRuneType.EMBER));
        flag(lines, Text.key("adapt.golemancy.help.rune.fire"), active.flag(config.emberFireImmuneByTier, GolemRuneType.EMBER));
        flag(lines, Text.key("adapt.golemancy.help.rune.lava"), active.flag(config.emberLavaImmuneByTier, GolemRuneType.EMBER));
      }
      case TIDE -> {
        add(lines, Text.key("adapt.golemancy.help.rune.radius"), effects.radiusBonus());
        flag(lines, Text.key("adapt.golemancy.help.rune.water"), active.flag(config.tideWaterBreathingByTier, GolemRuneType.TIDE));
        add(lines, Text.key("adapt.golemancy.help.rune.swim"), Math.min(GolemRunicAugments.MAX_FRACTION_STAT, active.value(config.tideSwimSpeedByTier, GolemRuneType.TIDE)));
      }
      case ORDER -> {
        add(lines, Text.key("adapt.golemancy.help.rune.channels"), effects.channelSlots());
        add(lines, Text.key("adapt.golemancy.help.rune.retry"), (1D - effects.reclaimDelayMultiplier()) * 100D);
      }
      case ENTROPY -> {
        add(lines, Text.key("adapt.golemancy.help.rune.yield"), effects.bonusYield() * 100D);
        int level = active.strongest(config.entropyWeaknessLevelByTier, GolemRuneType.ENTROPY);
        int seconds = active.count(config.entropyWeaknessSecondsByTier, GolemRuneType.ENTROPY);
        if (level > 0 && seconds > 0) {
          Map<String, Double> values = new LinkedHashMap<>(2);
          values.put("level", (double) level);
          values.put("value", (double) seconds);
          lines.add(new Line(Text.key("adapt.golemancy.help.rune.weakness"), values));
        }
      }
      case BULWARK -> {
        add(lines, Text.key("adapt.golemancy.help.rune.armor"), active.value(config.bulwarkArmorByTier, GolemRuneType.BULWARK));
        add(lines, Text.key("adapt.golemancy.help.rune.toughness"), active.value(config.bulwarkToughnessByTier, GolemRuneType.BULWARK));
        add(lines, Text.key("adapt.golemancy.help.rune.knockback"), Math.min(GolemRunicAugments.MAX_FRACTION_STAT, active.value(config.bulwarkKnockbackResistanceByTier, GolemRuneType.BULWARK)) * 100D);
      }
    }
    return lines;
  }

  private static List<String> gains(List<Line> now, List<Line> next) {
    List<String> gains = new ArrayList<>(next.size());
    for (Line after : next) {
      Line before = now.stream().filter(line -> line.key().equals(after.key())).findFirst().orElse(null);
      if (before == null) {
        gains.add(after.render());
      } else if (!before.equals(after)) {
        gains.add(after.render(before));
      }
    }
    return gains;
  }

  private static void add(List<Line> lines, Text key, double value) {
    if (Double.isFinite(value) && value != 0D) {
      lines.add(new Line(key, Map.of("value", value)));
    }
  }

  private static void flag(List<Line> lines, Text key, boolean active) {
    if (active) {
      lines.add(new Line(key, Map.of()));
    }
  }

  private static String number(double value) {
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
  }

  private record Line(Text key, Map<String, Double> values) {
    private String render() {
      Text text = key;
      for (Map.Entry<String, Double> value : values.entrySet()) {
        text = text.withMarkup(value.getKey(), number(value.getValue()));
      }
      return text.resolve();
    }

    private String render(Line before) {
      Text text = key;
      for (Map.Entry<String, Double> value : values.entrySet()) {
        Double was = before.values().get(value.getKey());
        String shown = Objects.equals(was, value.getValue()) || was == null ? number(value.getValue()) : number(was) + ARROW + number(value.getValue());
        text = text.withMarkup(value.getKey(), shown);
      }
      return text.resolve();
    }
  }
}
