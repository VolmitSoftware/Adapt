package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Crafting, first ability: armor you made a Masterwork, by crafting it or reforging it with Grand
 * Artisan, is cut for running. Each piece raises Slipstream's ceiling and Armor-Up's plating cap and keeps the plating
 * on for a while after the sprint ends; a full set also builds the ramp faster and gives one more Skyrunner charge.
 */
public final class TailoredStride extends PairAbility<TailoredStride.Config> {
  private static final Id CUE_TAILOR = Id.adapt("agility/tailored_stride");
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final int FULL_SET = 4;

  /** What the worn armor gave at the last sample: the level it was read at and how many pieces count. */
  private record Fit(int level, int pieces, long sampledAt) {
  }

  private final Map<UUID, Fit> fits = playerState();
  private final Map<UUID, Long> shown = playerState();

  public TailoredStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedPerPieceByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().platingPerPieceByLevel, level), 1), 2);
    statLore(v, Format.duration(getConfig().holdMillis, 0), 3);
    statLore(v, Format.f(byLevel(getConfig().fullSetRampByLevel, level), 2), 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Fit fit = sample(player, false);
    if (fit.pieces() >= FULL_SET && player.isOnGround()) {
      Skyrunner sky = owned(Skyrunner.ID, Skyrunner.class);
      if (sky != null) {
        sky.bonusCharges(player, getConfig().extraCharges, System.currentTimeMillis() + getConfig().bankMillis);
      }
    }
    if (fit.pieces() > 0 && player.isSprinting()) {
      long now = AgilityMoves.now();
      Long last = shown.get(player.uuid());
      if (last == null || now - last >= getConfig().cueEveryTicks) {
        shown.put(player.uuid(), now);
        fire(player, null, player.location(), false);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef player = e.player();
    Fit fit = sample(player, true);
    if (!e.isSprinting() && fit.pieces() > 0) {
      AgilityArmorUp armor = AgilityMoves.armorUp();
      if (armor != null) {
        armor.holdDrain(player.uuid(), System.currentTimeMillis() + getConfig().holdMillis);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    release(e.player().uuid());
    fits.remove(e.player().uuid());
    shown.remove(e.player().uuid());
  }

  /** The cached fit, re-read from the armor on the worn slots every {@code sampleTicks} or when {@code force} is set. */
  private Fit sample(PlayerRef player, boolean force) {
    long now = AgilityMoves.now();
    Fit held = fits.get(player.uuid());
    int level = getActiveLevel(player);
    if (!force && held != null && held.level() == level && now - held.sampledAt() < getConfig().sampleTicks) {
      return held;
    }
    int pieces = level > 0 ? pieces(player) : 0;
    Fit fit = new Fit(level, pieces, now);
    fits.put(player.uuid(), fit);
    if (held == null || held.level() != level || held.pieces() != pieces) {
      contribute(player.uuid(), level, pieces);
    }
    return fit;
  }

  private void contribute(UUID player, int level, int pieces) {
    Slipstream stream = AgilityMoves.slipstream();
    if (stream != null) {
      stream.ceilingBonus(player, getId(), pieces * byLevel(getConfig().speedPerPieceByLevel, level));
      stream.rampRate(player, getId(), pieces >= FULL_SET ? byLevel(getConfig().fullSetRampByLevel, level) : 1D);
    }
    AgilityArmorUp armor = AgilityMoves.armorUp();
    if (armor != null) {
      armor.capBonus(player, getId(), pieces * byLevel(getConfig().platingPerPieceByLevel, level));
    }
  }

  private void release(UUID player) {
    contribute(player, 0, 0);
  }

  /** Worn pieces whose Masterwork stamp names the wearer as the maker. */
  static int pieces(PlayerRef player) {
    int pieces = 0;
    for (EquipmentSlot slot : ARMOR) {
      if (player.uuid().equals(CraftingMasterwork.maker(player.inventory().armor(slot)))) {
        pieces++;
      }
    }
    return pieces;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int pieces = pieces(player);
    cue(player, new FxCue(CUE_TAILOR, FxArgs.builder().number("pieces", pieces).build()), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          fx.line(Particles.END_ROD, 0D, -1.2D, 0D, 4 + pieces * 2);
          fx.sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.25F, 1.4F);
        });
    return Outcome.QUIET;
  }

  @ConfigDescription("Armor you made a Masterwork raises Slipstream's ceiling and Armor-Up's plating cap; a full set builds speed faster and gives an extra air charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of base walking speed each piece adds to Slipstream's ceiling at levels 1, 2 and 3.", impact = "Higher values raise the top speed a full set reaches.")
    double[] speedPerPieceByLevel = {0.05D, 0.075D, 0.1D};
    @ConfigDoc(value = "Armor points each piece adds to Armor-Up's plating cap at levels 1, 2 and 3.", impact = "Higher values carry more plating into a fight.")
    double[] platingPerPieceByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Milliseconds the plating holds after you stop sprinting.", impact = "Higher values keep the plating on longer.")
    long holdMillis = 3_000L;
    @ConfigDoc(value = "How many times faster Slipstream's ramp builds with all four pieces at levels 1, 2 and 3.", impact = "Higher values reach top speed sooner.")
    double[] fullSetRampByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Skyrunner charges a full set adds every airtime.", impact = "Higher values give more air moves per jump.")
    int extraCharges = 1;
    @ConfigDoc(value = "Milliseconds a banked charge waits for the next take-off.", impact = "Higher values forgive a longer wait on the ground.")
    long bankMillis = 5_000L;
    @ConfigDoc(value = "Ticks between reads of the worn armor.", impact = "Lower values follow armor swaps sooner but cost more.")
    long sampleTicks = 10L;
    @ConfigDoc(value = "Ticks between stitch cues while you sprint.", impact = "Lower values keep the thread on screen more often.")
    long cueEveryTicks = 20L;
  }
}
