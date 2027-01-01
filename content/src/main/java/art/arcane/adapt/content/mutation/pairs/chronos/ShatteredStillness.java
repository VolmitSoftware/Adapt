package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Kinetics, third ability: a mace smash inside your own field breaks it at once, and every other mob
 * it pinned takes part of the smash. Ending the field ends all of the caster's fields, as the bubbles cannot be
 * closed one by one.
 */
public final class ShatteredStillness extends PairAbility<ShatteredStillness.Config> {
  private static final Id CUE = Id.adapt("chronos/shattered_stillness");

  private static final float SMASH_FALL = 1.5F;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, null);
  private final ThreadLocal<Boolean> shattering = ThreadLocal.withInitial(() -> false);

  public ShatteredStillness(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!fields.any() || shattering.get() || e.cause() != DamageCause.ENTITY_ATTACK
        || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || player.fallDistance() <= SMASH_FALL || !ItemKinds.isMace(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    StasisKit.Field field = fields.around(player.uuid(), target.location());
    if (field != null) {
      fire(player, target, target.location(), false, new Smash(e, field));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Smash smash = context(Smash.class);
    if (smash == null || smash.field().ended()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double damage = smash.event().damage() * byLevel(getConfig().shareByLevel, use.level());
    shattering.set(true);
    try {
      for (LivingRef living : StasisKit.pinned(this, smash.field(), StasisKit.MAX_PINNED)) {
        if (!living.uuid().equals(smash.event().entity().uuid()) && canPVE(player, living.location())) {
          living.damage(damage, player);
        }
      }
    } finally {
      shattering.set(false);
    }
    FrozenMoment moment = StasisKit.frozenMoment();
    if (moment != null) {
      moment.stasis.quit(player);
    }
    fields.endAll(player.uuid());
    ShockPort.current().shock(smash.event().entity().location(),
        new ShockSpec(smash.field().radius(), 0.6D, 8, player));
    FxArgs size = FxArgs.builder().number("radius", smash.field().radius()).build();
    cue(smash.field().center(), new FxCue(CUE, size), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.burst(Particles.CRIT, 8, smash.field().radius() / 2D);
          ChronosCues.shatterRig(this, smash.field().center(), player, smash.field().radius() * 0.4D,
              smash.field().radius());
        });
    return Outcome.INSTANT;
  }

  private record Smash(EntityDamageByEntityEvent event, StasisKit.Field field) {
  }

  @ConfigDescription("A mace smash inside your own field ends it, and every mob it pinned takes part of the smash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the smash dealt to every other pinned mob at levels 1, 2 and 3.", impact = "Higher values hit the whole field harder.")
    double[] shareByLevel = {0.3D, 0.45D, 0.6D};
  }
}
