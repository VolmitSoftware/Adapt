package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Chronos, second ability: a fallen servant rises again a few seconds later where it stood before the
 * killing blow, once, at part of its health, for the time it had left.
 */
public final class UnendingServant extends PairAbility<UnendingServant.Config> {
  private static final int MAX_TRACKED = 256;

  private final Map<UUID, Loc> footing = new ConcurrentHashMap<>();
  private final Set<UUID> risen = ConcurrentHashMap.newKeySet();

  public UnendingServant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().healthByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().delayTicks * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void onHurt(EntityDamageEvent e) {
    if (!(e.entity() instanceof MobRef servant) || e.finalDamage() >= servant.health() + servant.absorption()) {
      return;
    }
    PlayerRef owner = owner(servant);
    if (owner != null && getActiveLevel(owner) > 0) {
      if (footing.size() >= MAX_TRACKED) {
        footing.clear();
      }
      footing.put(servant.uuid(), servant.location());
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDeathEvent e) {
    if (!(e.entity() instanceof MobRef servant)) {
      return;
    }
    Loc spot = footing.remove(servant.uuid());
    PlayerRef owner = owner(servant);
    if (owner == null || getActiveLevel(owner) <= 0 || risen.remove(servant.uuid())) {
      return;
    }
    TragoulSkeletalServant pack = ServantRaises.pack();
    long expiresAt = pack == null ? 0L : pack.expiresAt(servant);
    long left = expiresAt == ServantPack.NEVER_EXPIRES || expiresAt <= 0L ? getConfig().fallbackLifetimeTicks
        : (expiresAt - System.currentTimeMillis()) / 50L;
    Loc at = spot != null ? spot : servant.location();
    int packSize = pack == null ? 1 : standing(pack, owner, servant.uuid()) + 1;
    fire(owner, null, at, false, new Fallen(at, (int) Math.max(getConfig().minimumLifetimeTicks, Math.min(Integer.MAX_VALUE, left)),
        packSize));
  }

  @Override
  public Outcome run(BlockUse use) {
    Fallen fallen = context(Fallen.class);
    if (fallen == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    double health = byLevel(getConfig().healthByLevel, use.level());
    AdaptApi.scheduler().runAt(fallen.at(), () -> rise(owner, fallen, health), getConfig().delayTicks);
    TragoulCues.play(this, fallen.at().add(0, 0.5D, 0), TragOulDeclarations.CUE_BONE_SCATTER, FxArgs.EMPTY,
        FxPriority.GAMEPLAY, owner, (FxEmitter fx) -> fx.burst(Particles.SOUL, 8, 0.3D));
    return Outcome.INSTANT;
  }

  private void rise(PlayerRef owner, Fallen fallen, double health) {
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (pack == null || !owner.isOnline()) {
      return;
    }
    AdaptApi.scheduler().runEntity(owner, () -> {
      if (standing(pack, owner, null) >= fallen.packSize()) {
        return;
      }
      MobRef again = pack.raise(owner, fallen.at(), ServantRaises.servantLevel(owner), fallen.lifetimeTicks(), true);
      if (again == null) {
        return;
      }
      if (risen.size() >= MAX_TRACKED) {
        risen.clear();
      }
      risen.add(again.uuid());
      again.setHealth(Math.max(1D, again.maxHealth() * health));
      TragoulCues.play(this, fallen.at().add(0, 1D, 0), TragOulDeclarations.CUE_BONE_REGATHER, FxArgs.EMPTY,
          FxPriority.GAMEPLAY, owner, (FxEmitter fx) -> fx
              .burst(Particles.REVERSE_PORTAL, 14, 0.4D)
              .sound(Sounds.ENTITY_SKELETON_AMBIENT, 0.8F, 0.6F));
    });
  }

  /**
   * Living servants of the owner that this ability did not raise, leaving out {@code except}. A replacement summoned
   * after the fall takes the fallen servant's place, so the pack never grows past the size it had when it fell.
   */
  private int standing(TragoulSkeletalServant pack, PlayerRef owner, @Nullable UUID except) {
    int count = 0;
    for (MobRef servant : pack.servants(owner.uuid())) {
      if (servant.isValid() && !servant.isDead() && !servant.uuid().equals(except) && !risen.contains(servant.uuid())) {
        count++;
      }
    }
    return count;
  }

  private static PlayerRef owner(MobRef servant) {
    UUID ownerId = TragoulSkeletalServant.getServantOwnerId(servant);
    return ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
  }

  private record Fallen(Loc at, int lifetimeTicks, int packSize) {
  }

  @ConfigDescription("A fallen servant rises again once where it stood before the killing blow, at part of its health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of its most health the servant rises with at levels 1, 2 and 3.", impact = "Higher values bring it back sturdier.")
    double[] healthByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Ticks between the fall and the rise.", impact = "Higher values leave you without the servant longer.")
    int delayTicks = 60;
    @ConfigDoc(value = "Shortest lifetime a risen servant gets, in ticks.", impact = "Higher values keep servants that fell near the end of their time.")
    long minimumLifetimeTicks = 100L;
    @ConfigDoc(value = "Lifetime of a risen servant whose first life never ran out, in ticks.", impact = "Higher values keep such servants longer.")
    long fallbackLifetimeTicks = 600L;
  }
}
