# AADS 3D Viewpoint Path Planning Optimizer

This repository contains a Java implementation of a constrained UAV 3D viewpoint path planning solver developed for the **Advanced Algorithms and Data Structures** project.

The task combines two coupled optimisation problems:

1. Select viewpoint-direction pairs that cover every sample point at least three times.
2. Construct a collision-free closed tour that starts and ends at the required start viewpoint.

The solver is implemented as a single-file Java program and reads a JSON instance from standard input. It outputs the selected route and viewing directions as JSON.

## Problem Overview

Given:

- A set of 3D viewpoints with coordinates and optional mandatory flags.
- A set of admissible viewing directions for each viewpoint.
- Direction-dependent precision scores.
- Sample points, each covered by a set of viewpoint-direction pairs.
- A collision/connectivity matrix describing which viewpoint transitions are feasible.

The solver aims to minimise travel distance while maximising accumulated precision, under these constraints:

- Each sample point must be covered by at least three selected viewpoint-direction pairs.
- The route must start and end at the start viewpoint.
- Every transition in the route must be collision-free.
- Only admissible directions may be selected.

## Optimisation Pipeline

The current `main` pipeline in `AADS.java` runs:

```text
JSON input
  -> Instance parsing and preprocessing
  -> Greedy direction selection
  -> BFS-based feasible route construction
  -> Collision-safe 2-opt refinement
  -> Hybrid Greedy / 2-opt / GA-inspired refinement
  -> JSON solution output
```

### 1. Instance Parsing

The program includes a lightweight recursive-descent JSON parser, so no external JSON library is required. `InstanceBuilder` converts the parsed JSON into typed objects:

- `Viewpoint`
- `SamplePoint`
- `DirectionPair`
- `CollisionMatrix`
- `Instance`

It also computes the pairwise Euclidean distance matrix and determines the start viewpoint using this priority:

1. `metadata.start_viewpoint`
2. first mandatory viewpoint
3. first viewpoint in the input

### 2. Greedy + BFS + Safe 2-opt Baseline

`GreedySolver2Opt` constructs the initial feasible solution:

- Greedily selects positive-precision directions using a weighted score based on precision and coverage gain.
- Repairs uncovered sample points, using negative-precision directions only when required.
- Builds a feasible route using nearest-neighbour expansion with BFS fallback through the collision graph.
- Applies collision-safe 2-opt, only accepting segment reversals whose new edges remain feasible.

### 3. Hybrid Greedy-2-opt GA-Inspired Refinement

`HybridGreedy2OptGAInspired` improves the greedy seed with deterministic refinement operators inspired by evolutionary search:

- Adds all positive-precision directions for already selected viewpoints.
- Removes negative-precision directions when coverage remains valid.
- Reconstructs a feasible route with BFS and safe 2-opt.
- Prunes viewpoints if coverage, connectivity, and the objective remain improved.

The implementation also contains experimental `HybridGreedy2OptSA` and `HybridGreedy2OptTabu` classes, used for comparison in the report. The default executable path uses the GA-inspired refinement.

## Repository Structure

```text
.
├── AADS.java
├── MingyuanLIU_20808220_AADS_Report.pdf
└── README.md
```

## Requirements

- Java 17 or newer is recommended.
- No third-party Java dependencies are required.

The code has been checked with:

```text
javac 21.0.10
```

## Usage

Compile:

```bash
javac AADS.java
```

Run with a JSON instance:

```bash
java AADS < input.json > output.json
```

On Windows PowerShell:

```powershell
javac AADS.java
Get-Content input.json | java AADS > output.json
```

## Input Format

The solver expects a top-level JSON object with fields such as:

```json
{
  "metadata": {
    "start_viewpoint": "v0",
    "weight": 100.0
  },
  "viewpoints": [
    {
      "id": "v0",
      "coordinates": { "x": 0.0, "y": 0.0, "z": 0.0 },
      "is_mandatory": true,
      "precision": {
        "d0": 12.5,
        "d1": -3.0
      }
    }
  ],
  "sample_points": [
    {
      "id": "s0",
      "coordinates": { "x": 1.0, "y": 2.0, "z": 3.0 },
      "covering_pairs": [
        ["v0", "d0"]
      ]
    }
  ],
  "collision_matrix": [
    [1, 1],
    [1, 1]
  ]
}
```

Notes:

- Coordinates may be provided either as nested `coordinates: {x, y, z}` or as flat `x`, `y`, `z` fields.
- `metadata.weight` and `metadata.lambda` are both accepted; the default weight is `100.0`.
- `sample_points[*].covering_pairs` stores pairs as `[viewpointId, directionId]`.
- `collision_matrix[i][j] = 1` means the transition is feasible.

## Output Format

The program writes JSON to standard output:

```json
{
  "metadata": {
    "num_viewpoints": 10,
    "objective": {
      "distance": 123.45,
      "precision": 678.90
    }
  },
  "sequence": [
    {
      "id": "v0",
      "angles": ["d0", "d1"]
    }
  ]
}
```

`sequence` is the closed visiting route. Each route item contains the viewpoint ID and the selected viewing directions at that viewpoint.

## Experimental Results

The accompanying report compares several solvers under identical runtime conditions. All tested solvers produced closed, legal routes with zero uncovered sample points.

| Solver | Distance | Precision | Objective | Time (ms) | Closed | Legal | Uncovered |
| --- | ---: | ---: | ---: | ---: | :---: | :---: | ---: |
| Greedy + 2-opt | 4722.71 | -1.3120e6 | 1.3121e8 | 94 | true | true | 0 |
| Hybrid-SA | 8678.58 | -5.1089e5 | 5.1098e7 | 90045 | true | true | 0 |
| Hybrid-GAInspired | 4607.89 | -3.4563e5 | 3.4567e7 | 539 | true | true | 0 |
| Hybrid-Tabu | 5104.31 | -3.6736e5 | 3.6742e7 | 60496 | true | true | 0 |

In the reported experiments, the GA-inspired refinement achieved the best overall objective, combining the shortest route with strong precision improvement over the greedy baseline.

## Report

For the full methodology, algorithms, experimental setup, and route visualisations, see:

```text
MingyuanLIU_20808220_AADS_Report.pdf
```

## Author

Mingyuan Liu
