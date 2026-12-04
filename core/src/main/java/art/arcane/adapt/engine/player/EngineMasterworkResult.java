package art.arcane.adapt.engine.player;

import art.arcane.adapt.api.player.MasterworkResult;
import art.arcane.adapt.platform.value.Id;

import java.util.Objects;
import java.util.Optional;

public record EngineMasterworkResult(Status status, Optional<Id> skill) implements MasterworkResult {
  public EngineMasterworkResult {
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(skill, "skill");
  }
}
