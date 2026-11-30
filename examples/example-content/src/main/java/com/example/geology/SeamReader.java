package com.example.geology;

import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Pickaxes leading Geology, first ability: ore broken with a pickaxe drops extra experience. It pays out, so placed
 * ore gives nothing.
 */
public final class SeamReader extends Signature<SeamReader.Config> {
  public SeamReader(MutationSlot slot) {
    super(slot);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("raw_iron"));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent event) {
    PlayerRef player = event.player();
    if (getActiveLevel(player) <= 0 || BonusBreaks.isActive(player) || !Rocks.isOre(event.block().type())
        || !Rocks.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, event.block().location(), Mutations.farmed(event.block()));
  }

  @Override
  public Outcome run(BlockUse use) {
    giveExp(use.player(), experience(use.level()));
    return Outcome.INSTANT;
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Override
  public void addSignatureStats(int level, StatLines lines) {
    statLore(lines, Format.f(experience(level)), 1);
  }

  private int experience(int level) {
    return getConfig().experiencePerLevel * level;
  }

  public static final class Config extends Signature.Config {
    @ConfigDoc("Experience points per ore for each level.")
    public int experiencePerLevel = 2;
  }
}
