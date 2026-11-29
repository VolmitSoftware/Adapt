package art.arcane.adapt.content.minion;

import art.arcane.adapt.platform.entity.MobRef;

import java.util.List;
import java.util.UUID;

public interface ServantPack {
  /** What {@link #expiresAt} returns for a servant that never expires. */
  long NEVER_EXPIRES = Long.MAX_VALUE;

  List<MobRef> servants(UUID owner);

  long expiresAt(MobRef servant);

  ServantOrder order(MobRef servant);

  boolean order(MobRef servant, ServantOrder order);

  boolean surrender(MobRef servant);

  void crumble(MobRef servant);
}
