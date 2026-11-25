# Contract-test fixtures

- `immersive-brewing-1.3.0-mods.toml` and `immersive-brewing-1.3.0-MANIFEST.MF`: extracted unchanged from the published
  Immersive Brewing 1.3.0 jar (CurseForge file 9683340, SHA-256
  `99ae2840b599d305037b9d3ea4ea207ecd1bff134172d02d1165bbc728b008e9`). They carry the shipped Diegesis range
  `[1.0.0-beta.10,1.0.0-beta.13)` that rejected beta.13; `test_dependency_contract.py` requires the current checker to fail
  them. Only the metadata is kept, never the mod binary.
