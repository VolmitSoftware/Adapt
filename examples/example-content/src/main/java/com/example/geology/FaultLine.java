package com.example.geology;

import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;

/** Geology leading Pickaxes, first ability: breaking natural stone with a pickaxe grants Haste, then rests. */
public final class FaultLine extends Signature<FaultLine.Config> {
  private static final Id HASTE = Id.minecraft("haste");

  public FaultLine(MutationSlot slot) {
    super(slot);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_pickaxe"));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent event) {
    PlayerRef player = event.player();
    if (getActiveLevel(player) <= 0 || BonusBreaks.isActive(player) || !Rocks.isStone(event.block().type())
        || !Rocks.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, event.block().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    addPotionStacks(use.player(), HASTE, 0, hasteTicks(use.level()), false);
    return Outcome.lasting(use.player(), hasteTicks(use.level()));
  }

  @Override
  public long cooldownMillis(int level) {
    return getConfig().cooldownMillis;
  }

  @Override
  public void addSignatureStats(int level, StatLines lines) {
    statLore(lines, Format.duration(hasteTicks(level) * 50L, 1), 1);
  }

  private int hasteTicks(int level) {
    return getConfig().hasteTicksPerLevel * level;
  }

  public static final class Config extends Signature.Config {
    @ConfigDoc("Haste duration in ticks for each level.")
    public int hasteTicksPerLevel = 60;
    @ConfigDoc("Wait after Haste is granted, in milliseconds.")
    public long cooldownMillis = 8_000L;
  }
}
