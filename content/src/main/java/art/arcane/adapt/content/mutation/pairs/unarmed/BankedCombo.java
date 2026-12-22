package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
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
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Unarmed leading Ranged, third ability: combo stacks you hold when you switch to a bow add damage to your next shot. */
public final class BankedCombo extends PairAbility<BankedCombo.Config> {
  private final Map<UUID, Bank> banks = new ConcurrentHashMap<>();
  private final Map<UUID, Banked> arrows = new ConcurrentHashMap<>();

  public BankedCombo(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    requires(art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perStackByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef player = e.player();
    ItemRef next = player.inventory().item(e.newSlot());
    int stacks = UnarmedKit.stacks(player);
    if (ShotFilter.launcher(getConfig().launchers, next) && stacks > 0 && getActiveLevel(player) > 0) {
      banks.put(player.uuid(), new Bank(stacks, System.currentTimeMillis() + getConfig().holdMillis));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || e.projectile() == null
        || !ShotFilter.launcher(getConfig().launchers, e.bow())) {
      return;
    }
    Bank bank = banks.remove(player.uuid());
    if (bank != null && System.currentTimeMillis() <= bank.until()) {
      fire(player, null, player.location(), false, new Shot(e.projectile(), bank.stacks()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Shot shot = context(Shot.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    if (arrows.size() > getConfig().maxTrackedShots) {
      arrows.values().forEach((Banked banked) -> banked.trail().end());
      arrows.clear();
    }
    FxAttach trail = Fx.attachForClients(this, shot.arrow(), new FxCue(UnarmedDeclarations.cue("banked"), FxArgs.builder()
        .integer("stacks", shot.stacks()).build()), FxKind.AESTHETIC, use.player());
    arrows.put(shot.arrow().uuid(), new Banked(1D + (shot.stacks() * byLevel(getConfig().perStackByLevel, use.level())),
        shot.stacks(), trail, use.player()));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef arrow) {
      Banked banked = arrows.remove(arrow.uuid());
      if (banked == null) {
        return;
      }
      banked.trail().end();
      if (!e.isCancelled()) {
        e.setDamage(e.damage() * banked.factor());
        Fx.cue(this, FxAnchors.contact(e.entity(), arrow.location()), new FxCue(UnarmedDeclarations.cue("banked_hit"),
                FxArgs.builder().integer("stacks", banked.stacks()).vector("direction", arrow.velocity()).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, banked.shooter(), (FxEmitter fx) -> fx
                .particle(Particles.CRIT, 4, 0D, 0D, 0D, 0.1D, 0.15D)
                .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.6F, 0.8F));
      }
    }
  }

  private record Banked(double factor, int stacks, FxAttach trail, PlayerRef shooter) {
  }

  private record Bank(int stacks, long until) {
  }

  private record Shot(EntityRef arrow, int stacks) {
  }

  @ConfigDescription("Combo stacks you hold when you switch to a bow add damage to your next shot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra shot damage per banked stack at levels 1, 2 and 3.", impact = "Higher values make the banked shot hit harder.")
    double[] perStackByLevel = {0.06D, 0.08D, 0.1D};
    @ConfigDoc(value = "Time the stacks stay banked after the switch, in milliseconds.", impact = "Higher values give more time to shoot.")
    long holdMillis = 5000L;
    @ConfigDoc(value = "Most banked shots remembered before old ones are dropped.", impact = "Higher values keep more shots in flight.")
    int maxTrackedShots = 64;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
  }
}
