/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class NetherPiglinBroker extends SimpleAdaptation<NetherPiglinBroker.Config> {
  public static final Id ID = Id.adapt("nether/piglin_broker");
  private static final Id PIGLIN = Id.minecraft("piglin");
  private static final Set<Id> GUARDED = Set.of(Id.minecraft("chest"), Id.minecraft("trapped_chest"),
      Id.minecraft("barrel"), Id.minecraft("ender_chest"), Id.minecraft("gold_block"), Id.minecraft("raw_gold_block"),
      Id.minecraft("gilded_blackstone"), Id.minecraft("gold_ore"), Id.minecraft("deepslate_gold_ore"),
      Id.minecraft("nether_gold_ore"));
  private static final int CALM_TICKS = 100;
  private static final Set<PiglinBarterEvent> BROKERED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

  private final Map<UUID, Long> provokedAt = playerState();

  public NetherPiglinBroker() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("gold_ingot"));
    setInterval(2300);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("gold_ingot"))
        .key("challenge_nether_piglin_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("gold_block"))
            .key("challenge_nether_piglin_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_nether_piglin_100", "nether.piglin-broker.improved-barters", 100, 300);
    registerMilestone("challenge_nether_piglin_2500", "nether.piglin-broker.improved-barters", 2500, 1000);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getExtraRollChance(level), 0), 1);
    statLore(v, Format.pc(getRareBonusChance(level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PiglinBarterEvent e) {
    if (BROKERED.remove(e)) {
      return;
    }
    PlayerRef broker = findBroker(this, e.piglin(), getConfig().brokerRange);
    if (broker == null) {
      return;
    }

    int level = getActiveLevel(broker);
    if (level <= 0) {
      return;
    }

    if (improve(this, e.piglin().location(), broker, e.outcome(), getExtraRollChance(level), getRareBonusChance(level),
        getAmountMultiplier(level))) {
      xp(broker, getConfig().xpOnBoostedBarter);
      addStat(broker, "nether.piglin-broker.improved-barters", 1);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!e.entity().type().equals(PIGLIN) || !(e.target() instanceof PlayerRef p) || !masterworked(p) || provoked(p)) {
      return;
    }
    withAdaptedPlayer(p, () -> {
      e.setCancelled(true);
      if (LayerPort.current().available()) {
        LayerPort.current().show(e.entity(), LayerSpec.of(NetherDeclarations.Layers.PIGLIN_CALM).forTicks(CALM_TICKS));
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    BlockRef block = e.clickedBlock();
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && block != null && guarded(block.type())) {
      provoke(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (guarded(e.block().type())) {
      provoke(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity().type().equals(PIGLIN) && e.causingEntity() instanceof PlayerRef attacker) {
      provoke(attacker);
    }
  }

  private void provoke(PlayerRef p) {
    if (masterworked(p) && hasActiveAdaptation(p)) {
      provokedAt.put(p.uuid(), System.currentTimeMillis());
    }
  }

  private boolean provoked(PlayerRef p) {
    Long at = provokedAt.get(p.uuid());
    return at != null && System.currentTimeMillis() - at <= getConfig().masterworkProvokedMillis;
  }

  /** Whether piglins guard {@code type}: a container or a gold block or ore. */
  public static boolean guarded(Id type) {
    return GUARDED.contains(type) || type.path().endsWith("shulker_box");
  }

  /**
   * Adds the extra roll and the rare bonus to a barter's outcome by chance and plays the toss from the piglin at
   * {@code from} to {@code broker}; returns whether anything was added.
   */
  public static boolean improve(Adaptation<?> owner, Loc from, PlayerRef broker, List<ItemRef> outcome,
                                double extraRollChance, double rareBonusChance, double amountMultiplier) {
    if (outcome.isEmpty()) {
      return false;
    }

    ThreadLocalRandom random = ThreadLocalRandom.current();
    boolean extraRoll = false;
    boolean rareBonus = false;
    if (random.nextDouble() <= extraRollChance) {
      ItemRef bonus = outcome.get(random.nextInt(outcome.size())).copy();
      int amount = Math.max(1, (int) Math.round(bonus.amount() * amountMultiplier));
      bonus.setAmount(Math.min(bonus.maxStackSize(), amount));
      outcome.add(bonus);
      extraRoll = true;
    }

    if (random.nextDouble() <= rareBonusChance) {
      outcome.add(getRareBonusRoll());
      rareBonus = true;
    }

    if (!extraRoll && !rareBonus) {
      return false;
    }

    Loc at = broker.location().add(0D, 1.0D, 0D);
    boolean bonus = rareBonus;
    AxeFidelity.cue(owner, from.add(0D, 1.2D, 0D), NetherDeclarations.Cues.BROKER_TOSS,
        FxArgs.builder().entity("target", broker.uuid()).flag("bonus", bonus).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, broker, () -> legacyImproveFx(owner, broker, at, bonus));
    return true;
  }

  private static void legacyImproveFx(ContentComponent owner, PlayerRef broker, Loc at, boolean rareBonus) {
    FxEmitter emit = Fx.now(owner, at, FxPriority.TRANSITION, FxKind.AESTHETIC, broker)
        .particle(Particles.HAPPY_VILLAGER, 10, 0D, 0.5D, 0D, 0.4D, 0.1D)
        .particle(Particles.WAX_ON, 6, 0D, 0.5D, 0D, 0.3D, 0.05D)
        .burst(Particles.CRIT, 4, 0.3D)
        .chord(Sounds.ENTITY_PIGLIN_ADMIRING_ITEM, 0.9F, 1.25F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.5F);
    emit.sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.3F, 1.2F);
    if (rareBonus) {
      emit.column(Particles.END_ROD, 3, 1.2D)
          .particle(Particles.FLASH, 1, 0D, 0.5D, 0D, 0D, 0.0D)
          .sound(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.5F, 1.3F);
    }
  }

  /** Marks a barter another adaptation already brokered, so this one does not add its rolls a second time. */
  public static void markBrokered(PiglinBarterEvent e) {
    BROKERED.add(e);
  }

  /** The nearest player within {@code range} of the piglin who holds {@code owner}, or null. */
  public static PlayerRef findBroker(Adaptation<?> owner, EntityRef piglin, double range) {
    PlayerRef best = null;
    double bestDist = Double.MAX_VALUE;
    double rangeSquared = range * range;
    Loc piglinLocation = piglin.location();
    for (EntityRef nearby : piglin.nearbyEntities(range, range, range)) {
      if (!(nearby instanceof PlayerRef p)) {
        continue;
      }
      if (!owner.hasActiveAdaptation(p)) {
        continue;
      }

      double d = p.location().distanceSquared(piglinLocation);
      if (d > rangeSquared) {
        continue;
      }
      if (d < bestDist) {
        best = p;
        bestDist = d;
      }
    }

    return best;
  }

  private static ItemRef getRareBonusRoll() {
    ItemOps items = AdaptApi.platform().host().items();
    return switch (ThreadLocalRandom.current().nextInt(5)) {
      case 0 -> items.create(Id.minecraft("ender_pearl"), 1);
      case 1 -> items.create(Id.minecraft("obsidian"), 2);
      case 2 -> items.create(Id.minecraft("string"), 4);
      case 3 -> items.create(Id.minecraft("iron_nugget"), 6);
      default -> items.create(Id.minecraft("spectral_arrow"), 2);
    };
  }

  public double getExtraRollChance(int level) {
    return Math.min(getConfig().maxExtraRollChance, getConfig().extraRollChanceBase + (getLevelPercent(level) * getConfig().extraRollChanceFactor));
  }

  public double getRareBonusChance(int level) {
    return Math.min(getConfig().maxRareBonusChance, getConfig().rareBonusChanceBase + (getLevelPercent(level) * getConfig().rareBonusChanceFactor));
  }

  public double getAmountMultiplier(int level) {
    return Math.max(1.0, getConfig().amountMultiplierBase + (getLevelPercent(level) * getConfig().amountMultiplierFactor));
  }


  @ConfigDescription("Nearby piglin bartering can yield extra or improved rolls.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Broker Range for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double brokerRange = 18;
    @ConfigDoc(value = "Controls Extra Roll Chance Base for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double extraRollChanceBase = 0.1;
    @ConfigDoc(value = "Controls Extra Roll Chance Factor for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double extraRollChanceFactor = 0.45;
    @ConfigDoc(value = "Controls Max Extra Roll Chance for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxExtraRollChance = 0.6;
    @ConfigDoc(value = "Controls Rare Bonus Chance Base for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double rareBonusChanceBase = 0.03;
    @ConfigDoc(value = "Controls Rare Bonus Chance Factor for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double rareBonusChanceFactor = 0.2;
    @ConfigDoc(value = "Controls Max Rare Bonus Chance for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxRareBonusChance = 0.25;
    @ConfigDoc(value = "Controls Amount Multiplier Base for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double amountMultiplierBase = 1.0;
    @ConfigDoc(value = "Controls Amount Multiplier Factor for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double amountMultiplierFactor = 0.5;
    @ConfigDoc(value = "Controls Xp On Boosted Barter for the Nether Piglin Broker adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpOnBoostedBarter = 12;
    @ConfigDoc(value = "Time piglins may attack you after you hit one, open a container they guard or break their gold while Nether is masterworked, in milliseconds.", impact = "Higher values keep piglins hostile longer after you provoke them.")
    long masterworkProvokedMillis = 30000;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
