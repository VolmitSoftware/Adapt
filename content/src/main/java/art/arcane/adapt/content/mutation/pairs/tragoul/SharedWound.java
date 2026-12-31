package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulGlobe;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** TragOul leading Swords, third ability: the mobs that share a sword hit through Globe of Pain bleed as well. */
public final class SharedWound extends PairAbility<SharedWound.Config> {
  private static final Rgb BLOOD = Rgb.of(0x8A0303);
  private final ThornsHitsGlobe hits = new ThornsHitsGlobe(playerState());
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef source, double dealt) -> {
  });

  public SharedWound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(TragoulGlobe.ID, Witherblade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().mobsByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = false)
  public void opened(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      hits.open(e);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void closed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    List<LivingRef> shares = hits.close(e);
    if (shares == null || shares.isEmpty() || !ItemKinds.isSword(player.inventory().mainHand())
        || ThornsHits.level(player, TragoulGlobe.ID) <= 0) {
      return;
    }
    fire(player, null, null, false, new Shares(shares));
  }

  @Override
  public Outcome run(BlockUse use) {
    Shares shares = context(Shares.class);
    PlayerRef player = use.player();
    Witherblade blade = PairAbility.owned(Witherblade.ID, Witherblade.class);
    int bladeLevel = blade == null || !blade.isEnabled() ? 0 : blade.getActiveLevel(player);
    if (shares == null || bladeLevel <= 0) {
      return Outcome.MISSED;
    }
    int left = byLevel(getConfig().mobsByLevel, use.level());
    int pulses = SwordBleed.procCount(blade.getDurationMillis(bladeLevel));
    double damage = blade.getBleedDamage(bladeLevel);
    int bled = 0;
    for (LivingRef target : shares.targets()) {
      if (bled >= left) {
        break;
      }
      if (!target.isValid() || target.isDead() || !canDamageTarget(player, target)) {
        continue;
      }
      if (bleed.start(target, player, damage, pulses)) {
        TragoulCues.play(this, target, TragOulDeclarations.CUE_BLEED_DRIPS,
            FxArgs.builder().number("h", target.height() * 0.6D).build(), FxPriority.COMBAT, player,
            (FxEmitter fx) -> fx.dustBurst(BLOOD, 6, 0.3D, 1F));
        bled++;
      }
    }
    return bled > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private record Shares(List<LivingRef> targets) {
  }

  @ConfigDescription("Mobs that share a sword hit through Globe of Pain bleed as Bloody Blade bleeds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most sharing mobs that bleed, at levels 1, 2 and 3.", impact = "Higher values spread the bleed through bigger crowds.")
    int[] mobsByLevel = {2, 3, 5};
  }
}
