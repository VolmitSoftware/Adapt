package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Pickaxe, third ability: a hit you take while mining adds a Stone Skin stack from Eternal Pick, the
 * upgrade that stands in for Stone Skin.
 */
public final class HardHide extends PairAbility<HardHide.Config> {
  private static final int FLECK_TICKS = 200;
  private final Map<UUID, Long> mining = playerState();

  public HardHide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
    requires(EternalPick.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().miningMillis, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled() && ItemKinds.isPickaxe(e.player().inventory().mainHand()) && getActiveLevel(e.player()) > 0) {
      mining.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    Long mined = player == null ? null : mining.get(player.uuid());
    if (mined != null && System.currentTimeMillis() - mined <= getConfig().miningMillis
        && HunterKit.level(player, EternalPick.ID) > 0) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EternalPick pick = PairAbility.owned(EternalPick.ID, EternalPick.class);
    if (pick == null || !pick.hardenStack(use.player())) {
      return Outcome.MISSED;
    }
    HunterFidelity.layer(use.player(), HunterFidelity.LAYER_STONE_FLECKS, 1, new Rgb(130, 130, 130), FLECK_TICKS);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A hit you take while mining adds an Eternal Pick Stone Skin stack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after a pickaxe break you count as mining, in milliseconds.", impact = "Higher values let hits further from the last break count.")
    long miningMillis = 3_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
