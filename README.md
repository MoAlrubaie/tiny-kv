# tiny-kv

[![CI](https://github.com/MoAlrubaie/tiny-kv/actions/workflows/ci.yml/badge.svg)](https://github.com/MoAlrubaie/tiny-kv/actions/workflows/ci.yml)
![Java 21+](https://img.shields.io/badge/java-21%2B-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE)

A tiny replicated key-value store in plain Java. It keeps N copies of each key. A write waits
until W copies have it, and a read waits for R answers. The demo sends the same requests through
every W and R, and prints what each setting promises and what it costs.

The rule is short: if W + R is more than N, every read finds the last finished write, because any
W copies and any R copies share at least one. Two things are easy to miss. Waiting for more copies
is slower, and fails more often when a machine is down. And the rule promises less than it seems
to. This repo shows both, in about 5 seconds once the first build has downloaded Maven.

## Quick start

You need Java 21 or newer and `make`. Maven comes with the repo (`./mvnw`).

```bash
git clone https://github.com/MoAlrubaie/tiny-kv.git
cd tiny-kv
make demo
```

```text
tiny-kv  N=3  seed=7

29,709 writes and 70,291 reads of 10 keys, sent through 3 coordinators to 3 copies
  Most messages take about 1 ms. 5% are much slower and 0.5% get lost.
  One node is down from second 40 to second 61 of 101, and nobody tells it what it missed.
  A request fails if too few copies answer within 100 ms.

1. The same requests and the same luck, with every W and R
                       stale   failed   failed   write ms             read ms
  W + R   over 3?      reads   writes    reads    typical      p99    typical      p99
  1 + 1   no           1,798        1        3        1.5      3.1        1.5      3.1
  1 + 2   no              43        1      452        1.5      3.1        2.0     69.6
  1 + 3   yes              -        1   16,639        1.5      3.1        3.4    100.0
  2 + 1   no           1,248      184        3        2.0     64.8        1.5      3.1
  2 + 2   yes              -      184      452        2.0     64.8        2.0     69.6
  2 + 3   yes              -      184   16,639        2.0     64.8        3.4    100.0
  3 + 1   yes              -    6,836        3        3.4    100.0        1.5      3.1
  3 + 2   yes              -    6,836      452        3.4    100.0        2.0     69.6
  3 + 3   yes              -    6,836   16,639        3.4    100.0        3.4    100.0

2. What the rule does not promise
                                    stale     went    saw a    write     failed  read ms
  W + R                             reads     back  failure  dropped      reads      p99
  2 + 2                                 -       15      360    2,357        452     69.6
  2 + 2, read repair                    -        -      358    2,357        515     77.4
  2 + 2, one clock 20 ms behind     6,613       25      330    2,398        452     69.6

Result
  W + R > 3    0 stale reads
  otherwise    3,089 stale reads
```

The numbers are the same every run. The delays, the lost messages and the requests come from a
seed, and time is simulated: the clock jumps from one event to the next. The demo exits non-zero
if a setting with W + R > N has a stale read, if no other setting has one, or if a read goes
back in time with read repair on.

How to read the columns:

| Column | Meaning |
| --- | --- |
| stale reads | Reads that missed a write that had finished before they began |
| failed writes, failed reads | Requests that did not hear from enough copies within 100 ms |
| typical, p99 | Half of all requests took at most this long, and 99 in 100. A failed one counts with the 100 ms it waited |
| went back | Reads that returned an older value than another read that had finished before they began |
| saw a failure | Reads that returned a write whose client was told that it failed |
| write dropped | Writes that were confirmed, and replaced by another confirmed write at the same moment |

What to notice:

- **The rule holds, and it is exact.** All six settings with W + R > 3 have no stale read. All
  three others have some.
- **1 + 2 is the trap.** It has 43 stale reads in 70,291. That is easy to miss in testing, and
  nothing promises that it stays rare.
- **Waiting for all three is expensive.** With one of three machines down, nothing that needs all
  three can finish. Most of the 6,836 failed writes of 3 + 1 and the 16,639 failed reads of 1 + 3
  come from there.
- **2 + 2 is the middle.** It keeps working with one machine down. The price is in the slowest
  requests: two of three have to be quick, and while one is down, there is no spare.

## How it works

```mermaid
flowchart LR
    C["Clients"] --> X["Coordinators<br/>give each write a version,<br/>wait for W or R answers"]
    X -->|"to all copies"| N["Network<br/>delays and loses<br/>messages"]
    N --> A[("Node 0")]
    N --> B[("Node 1")]
    N --> D[("Node 2<br/>down for a while")]
```

- **[`Coordinator`](src/main/java/io/github/moalrubaie/tinykv/Coordinator.java)** takes requests
  from clients. There are three, none is in charge, and they don't know about each other. Both
  reads and writes go to all N copies, and W and R only say how many answers to wait for. A read
  returns the newest of its first R answers.
- **[`Node`](src/main/java/io/github/moalrubaie/tinykv/Node.java)** is a map from a key to a value
  and its version. It keeps the newer of two versions, so it doesn't matter in which order
  messages arrive.
- **[`Version`](src/main/java/io/github/moalrubaie/tinykv/Version.java)** is the coordinator's
  clock, then the coordinator's id, so that two writes never tie. The highest one wins.
- **[`Network`](src/main/java/io/github/moalrubaie/tinykv/Network.java)** and
  **[`VirtualTime`](src/main/java/io/github/moalrubaie/tinykv/VirtualTime.java)** simulate the
  rest. The luck of a message depends on the seed and on which message it is, so every setting
  meets the same slow and lost ones
  ([`RandomDelays`](src/main/java/io/github/moalrubaie/tinykv/demo/RandomDelays.java)).
- **[`History`](src/main/java/io/github/moalrubaie/tinykv/demo/History.java)** is the judge. It
  sees only what the clients saw, with the real start and end of each request.

## What it demonstrates

**1. Overlap is counting, not luck.** Put W copies and R copies into N places. If W + R > N, they
must share one. [`OverlapTest`](src/test/java/io/github/moalrubaie/tinykv/OverlapTest.java) goes
through every group of W and every group of R, for 1 to 5 copies, and finds a stale read exactly
when the rule allows one.

**2. The promise covers finished writes only.** A failed write is not undone. "Failed" means that
fewer than W copies answered, and those that got the value keep it. In the run above, 360 reads
with 2 + 2 returned a value whose client had been told that it failed.

**3. A new value can disappear again.** While a write is on its way, or after it failed halfway,
one copy has it and two don't. One read asks the first copy and returns the new value. The next
one asks the other two and returns the old one. Neither is stale by the rule, but the second went
back in time: 15 reads with 2 + 2.

**4. Read repair fixes that, and has a price.** Before a read returns a value, it makes sure that
W copies have it. If the answers don't show that already, it sends the value to all copies and
waits again. No read goes back anymore, but 63 more fail, because the second trip can fail too.
The same step is in the paper by
[Attiya, Bar-Noy and Dolev](https://groups.csail.mit.edu/tds/papers/Attiya/TM-423.pdf), and
Cassandra does something close to it in its
[blocking read repair](https://cassandra.apache.org/doc/latest/cassandra/managing/operating/read_repair.html).

**5. Two writers still need an order.** If two clients write the same key at the same moment, both
hear "saved", and the later version replaces the other one. That happened to 2,357 of the 29,709
writes, because the keys here are very busy. No choice of W and R prevents it. A counter or a
balance needs "only if it has not changed", which this store doesn't have.

**6. The order comes from clocks.** The last line of section 2 has 2 + 2 as before, but the clock
of one of the three coordinators is 20 ms behind. A write it takes can get a lower version than
one that finished before it. Then it loses, although it came later and its client heard "saved":
6,613 stale reads. The overlap still works. It finds the highest version, and that is not the last
write anymore.

## Options

Pass options through `DEMO_ARGS`, for example `make demo DEMO_ARGS="--n 5"`.

| Option | Default | Meaning |
| --- | --- | --- |
| `--n` | 3 | Copies of each key. Section 2 uses a majority for both W and R |
| `--requests` | 100000 | Reads and writes to send |
| `--seed` | 7 | Change it for a different, but repeatable, run |

With `--n 5`, 1 + 4 has no stale read although nothing promises it. Four of five copies would have
to be late at once, and that did not happen in this run.

## Project layout

| Path | What it is |
| --- | --- |
| [`src/main/java/.../tinykv/`](src/main/java/io/github/moalrubaie/tinykv/) | The store: coordinator, nodes, versions, and the simulated network and clock |
| [`src/main/java/.../tinykv/demo/`](src/main/java/io/github/moalrubaie/tinykv/demo/) | The demo: requests, delays, the judge and the tables |
| [`src/test/java/.../tinykv/`](src/test/java/io/github/moalrubaie/tinykv/) | The tests |

Start with `Coordinator`. The whole idea is in there.

## Tests

```bash
make test
```

- `OverlapTest`: every W and R for 1 to 5 copies, with every group of copies that can hold the
  write and every group that can answer the read.
- `ClaimTest`: 100 seeds, with 3 and with 5 copies. No stale read when W + R > N, with and without
  read repair, and with read repair no read goes back. With 3 copies, every other setting has
  stale reads. Waiting for more copies is never faster and never fails less.
- `LimitsTest`: each limit above as a small story with messages chosen by hand.
- `NodeTest` and `HistoryTest`: late messages, a node that comes back, and the judge against
  histories with a known answer.
- `DemoTest`: the claims of the default run, and that this README shows exactly what it prints.

CI runs the tests and `make demo` on Java 21 and 25.

## What this is not

- **Not a database.** Everything is in memory and in one process, on one thread. There is no real
  network, no server to start and no process to kill. The numbers compare settings with each
  other, and say nothing about the speed of a real store.
- **Not safe against a lost disk.** A node that was down here still has its old data. One that came
  back empty would answer "never heard of it", and that breaks the promise of W + R > N.
- **No sloppy quorum.** In
  [Dynamo](https://www.allthingsdistributed.com/files/amazon-dynamo-sosp2007.pdf) (section 4.6),
  another machine can stand in for one that is down, and its answer counts. Writes go on, but the
  W and the R copies no longer have to share one, even if W + R > N.
- **No vector clocks.** Dynamo can keep two versions that did not know about each other and let the
  application merge them. Here the highest version wins, as in
  [Cassandra](https://cassandra.apache.org/doc/latest/cassandra/architecture/dynamo.html), which
  also depends on synchronized clocks for that.
- **No repair in the background.** Nobody tells a node what it missed. It catches up when a key is
  written again, or read with read repair on.
- **No partitioning.** Every node has every key. A larger store would use consistent hashing to
  choose N nodes for each key, and the rule would be the same for each of them.
- **No deletes, transactions or compare-and-set.** Overlapping copies are not consensus.

How stale reads are in practice when W + R is not more than N is the question of
[Probabilistically Bounded Staleness](https://www.vldb.org/pvldb/vol5/p776_peterbailis_vldb2012.pdf).

## License

[MIT](LICENSE)
