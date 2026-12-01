# Hybrid Mario Level Generator: Grammar + Genetic Algorithm + A\*-Agent Repair

This repository is a fork of the [Mario AI Framework](https://github.com/amidos2006/Mario-AI-Framework) (v0.8.0) with one new
level generator, `levelGenerators.project4`, and the tooling used to evaluate it.

* **Generated levels:** `levels/MNA/lvl-1.txt … lvl-24.txt`
* **Write-up:** [`DESCRIPTION.pdf`](DESCRIPTION.pdf)

## Results at a glance (details: `results/summary.md`)

| | |
|---|---|
| levels delivered | 24 in `levels/MNA/` (≥ 20 required) |
| A\* agent finishes the level | 24/24, in 3/3 independent runs each; 0 static-validator violations |
| reproducibility | same seed + parameters ⇒ identical level (5/5 with agent, 20/20 structural) |
| GA vs. best random genome (30 runs) | fitness 3.61 → 6.12, pacing error 0.107 → 0.032 |
| difficulty control (24 levels) | τ vs. mean segment difficulty r = 0.89; τ vs. hazards r = 0.63 |
| repair stage (weak verifier, 10 hard levels) | wins 0/10 → 10/10 |

## How the generator works (30-second version)

1. **Constructive (grammar).** A level body is a sequence of up to 16 *segments* drawn from 9 types
   (`FLAT, REWARD, STAIRS, HILL, PIPES, ENEMIES, BULLET, GAP, BRIDGE`). A *genome* stores
   `(type, difficulty, length, detail-seed)` per segment. The builder expands it into tiles while enforcing fairness rules
   (run-up and landing around every pit, jump-able pit widths and step heights, rest segment after a hard one, no enemies next to pits or near start/end, telegraphing coins over pits).
2. **Search (genetic algorithm).** Population 48, 60 generations, tournament selection, one-point crossover, per-gene mutation, elitism.
   Fitness = match to a designer-chosen *tension curve* (`RAMP`, `WAVE` or `ARC` scaled by a difficulty parameter τ)
   + segment variety + reward placement (early power-up, blocks, coins) − repetition − too much empty space − hazard-density shortfall
   − 10 × every violation found by an independent static validator.
3. **Agent repair.** The best individual is played by the framework's A\* agent (Robin Baumgarten). If it fails, the death position is mapped to the
   responsible segment, that segment's difficulty is reduced (or it becomes a rest area) and the level is rebuilt – up to 8 times.

Everything is driven by a single `long` seed (plus τ and tension shape, which default to values derived from the seed), so the structural
stages are exactly reproducible.

## Requirements

* JDK 8 or newer (tested with OpenJDK 21). No other dependency: the generator only uses the Java standard library and the framework's own classes.
* Nothing else to install. The commands below use `bash`; on Windows PowerShell use `;` instead of `:` in classpaths.

## Setup

```bash
git clone <this repo>
cd <this repo>
mkdir -p out
javac -nowarn -d out $(find src -name "*.java")        # compile framework + generator
```

On Windows PowerShell: `javac -nowarn -d out (Get-ChildItem -Recurse src -Filter *.java).FullName`.
Run everything **from the repository root** (the game loads sprites from `./img`).

## Run the generator

```bash
# one level, verified by A*, printed to the console and saved
java -cp out GenerateHybridLevel --seed 42 --out my-level.txt

# choose the difficulty (0.3 easy … 0.85 hard) and the tension curve (RAMP | WAVE | ARC)
java -cp out GenerateHybridLevel --seed 42 --tau 0.8 --shape ARC --out hard.txt

# watch the A* agent play it (opens a window)
java -cp out GenerateHybridLevel --seed 42 --play

# structural stages only (no agent), instant
java -cp out GenerateHybridLevel --seed 42 --no-agent

# use a different (weaker) agent as the verifier: forces repairs on hard levels
java -cp out GenerateHybridLevel --seed 7001 --tau 0.8 --verifier sergeyKarakovskiy
```

Play a generated level yourself: in `src/PlayLevel.java` use `game.playGame(getLevel("./levels/MNA/lvl-1.txt"), 200, 0)`.

From code (same interface as every framework generator):

```java
MarioLevelGenerator g = new levelGenerators.hybrid.LevelGenerator(42 /*seed*/, 0.7 /*tau*/, LevelEvaluator.Shape.WAVE);
String level = g.getGeneratedLevel(new MarioLevelModel(150, 16), new MarioTimer(5 * 60 * 1000));
```

## Reproduce the 24 submitted levels and every experiment

```bash
java -cp out GenerateBatch --team MNA          # ≈ 15 min on a 2-core machine (the baseline comparison dominates)
# quick smoke test that does NOT touch the submitted levels:
java -cp out GenerateBatch --team Smoke --count 3 --baseline 2 --ablation 3 --levels out/smoke --results out/smoke-results
```

`GenerateBatch` (a) generates 24 levels where seed, τ and shape are a pure function of the level index,
(b) validates each one with 3 independent A\* runs and a similarity filter, (c) writes `levels/<team>/lvl-k.txt`, `results/metrics.csv`, `results/summary.md`,
(d) re-runs the reproducibility test, the comparison with the framework's `linear`, `notch` and `benWeber` generators, the GA ablation and the repair-stage demo.
Timings of the A\* agent depend on the machine, so baseline numbers (which use un-seeded framework generators) and borderline agent results can differ slightly between runs; the committed levels are the ones used in the reports.

Re-render the pictures:

```bash
java -cp out RenderLevels results/img/sheet.png levels/MNA/lvl-1.txt levels/MNA/lvl-9.txt levels/MNA/lvl-14.txt
```

## Repository map

| Path | What |
|---|---|
| `src/levelGenerators/project4/LevelGenerator.java` | `MarioLevelGenerator` implementation: runs the three stages |
| `.../Genome.java`, `SegmentType.java` | genotype and the nine segment types of the grammar |
| `.../LevelBuilder.java` | constructive stage (genome → tiles, fairness / pacing rules) |
| `.../LevelValidator.java` | independent static fairness checker (hard constraints) |
| `.../LevelEvaluator.java` | fitness function and level metrics (tension curve, variety, rewards, density) |
| `.../Evolver.java` | genetic algorithm |
| `.../AgentRepair.java` | A\* playthrough and targeted repair |
| `src/GenerateProjectLevel.java` | command-line entry point (one level) |
| `src/GenerateBatch.java` | produces the level folder and all experiment results |
| `src/RenderLevels.java` | draws level files as PNG |
| `levels/MNA/` | **the 24 generated levels** |


## Third-party code and libraries

| Item | Use | License / source |
|---|---|---|
| [Mario AI Framework](https://github.com/amidos2006/Mario-AI-Framework) 0.8.0 (Ahmed Khalifa et al.; based on Notch's Infinite Mario Bros) | game engine, level format, `MarioLevelGenerator` interface, level model | see upstream repository |
| `agents.robinBaumgarten` (Robin Baumgarten's A\* agent, bundled with the framework) | playtesting agent used for repair and validation | bundled, unchanged |
| `agents.sergeyKarakovskiy`, `agents.spencerSchumann` (bundled agents) | "casual player" proxies in the experiments | bundled, unchanged |
| `levelGenerators.linear`, `notch`, `benWeber` (bundled generators) | baselines in the comparison only | bundled, unchanged |
| Java standard library (`java.util`, `java.awt`, `javax.imageio`) | everything else | OpenJDK |

No external libraries were added, and no level data from the framework's example levels was copied into the generator.
The grammar's design (segment types, pacing curves, hybrid constructive + search + agent repair) follows ideas from the PCG literature cited in the framework README
(rule-based generation, search-based PCG, and agent-based playtesting as a fitness/repair signal); the code is original.

## Limitations

* "Playable" is established with A\* agents, which are better than most human players; fairness for people is addressed by construction (run-ups, jumpable pits, rest areas), not measured with human playtests.
* Only one level height (16) is exercised; widths other than 150 work but were not tuned.
* Repairing a level with a weak verifier flattens its tension curve (see `results/summary.md`, section 6; `DESCRIPTION.md` §3–4).
