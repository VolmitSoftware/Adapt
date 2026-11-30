package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Optional;

/**
 * Golemancy leading Seaborne, third ability: your golems standing in water or rain regenerate as Brine Skin heals you
 * and take less damage while wet. Frost golems are left out.
 */
public final class BrineGolems extends PairAbility<BrineGolems.Config> {
  private static final Id REGENERATION = Id.minecraft("regeneration");

  public BrineGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().regenerationByLevel, level) + 1, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), Mutations.farmed(player, null));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof MobRef body)) {
      return;
    }
    Optional<GolemHandle> golem = Golems.of(body).filter((GolemHandle h) -> h.body() != GolemBody.FROST);
    PlayerRef owner = golem.map(Golems::owner).orElse(null);
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level > 0 && wet(body)) {
      e.setDamage(e.damage() * (1D - byLevel(getConfig().reductionByLevel, level)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    List<GolemHandle> golems = Golems.near(use.player(), getConfig().radius, (GolemHandle h) -> h.body() != GolemBody.FROST);
    int amplifier = byLevel(getConfig().regenerationByLevel, use.level());
    int soaked = 0;
    for (GolemHandle golem : golems) {
      if (soaked >= getConfig().maxGolems) {
        break;
      }
      MobRef body = golem.entity();
      if (body.health() < body.maxHealth() && wet(body)) {
        soaked++;
        AdaptApi.scheduler().runEntity(body, () -> body.addEffect(EffectInstance.of(REGENERATION, getConfig().regenerationTicks, amplifier)));
      }
    }
    return soaked > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean wet(MobRef body) {
    if (body.isInWater()) {
      return true;
    }
    Loc at = body.location();
    return at.world() != null && at.world().isRainingAt(at.blockX(), at.blockY() + 1, at.blockZ());
  }

  @ConfigDescription("Your golems in water or rain regenerate and take less damage. Frost golems are left out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Regeneration amplifier given to wet golems at levels 1, 2 and 3; 0 is Regeneration I.", impact = "Higher values heal wet golems faster.")
    int[] regenerationByLevel = {0, 0, 1};
    @ConfigDoc(value = "Share of damage wet golems ignore at levels 1, 2 and 3.", impact = "Higher values make wet golems tougher.")
    double[] reductionByLevel = {0.05D, 0.1D, 0.15D};
    @ConfigDoc(value = "Ticks each Regeneration lasts; it is renewed while the golem stays wet.", impact = "Higher values keep healing a while after the golem dries off.")
    int regenerationTicks = 60;
    @ConfigDoc(value = "Blocks from you within which your golems are checked.", impact = "Higher values reach golems farther away.")
    double radius = 48D;
    @ConfigDoc(value = "Most golems given Regeneration in one pulse.", impact = "Higher values heal bigger groups at once.")
    int maxGolems = 16;
  }
}
