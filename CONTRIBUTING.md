# Contributing to optcg

optcg is open source but closed to contributions. The code is public under the [MIT License](LICENSE), so you're free to read it, run it, fork it and build on it. The project itself is written by one maintainer, so **pull requests aren't accepted**.

This is a personal learning and portfolio project. [DEVLOG.md](DEVLOG.md) records which parts were designed and written by hand and which were AI-assisted, and that record only holds if the maintainer writes all the code.

## What you can do

- **Report a card that plays wrong.** Use the *Card behaves incorrectly* issue template. Give the card ID, what should happen (with a § reference to the [Comprehensive Rules](https://en.onepiece-cardgame.com/pdf/rule_comprehensive.pdf) if you can), and what the engine did.
- **Report any other bug.** Use the *Bug report* template, with steps to reproduce. Include the seed the game printed, so the game can be replayed.
- **Point out a rules mistake** in [documentation/rules.md](documentation/rules.md), with the § it contradicts.
- **Fork it.** The MIT License lets you take the code in your own direction. Please keep the no-card-text rule below in your fork too.

Reports are read, but there's no promise of a reply or a fix on any timeline. Feature requests may be closed if they don't fit the [MVP](MVP.md) or the [roadmap](ROADMAP.md).

## What isn't accepted

- **Pull requests.** They'll be closed without review, however good they are. If you've found a fix, open an issue that describes it. The idea is welcome, but the code will be written separately.
- **Patches, code or diffs posted in issues.** For the same reason, describe the problem and the fix in words, or link to your fork.

## The one hard rule: no card text, no card art

"One Piece Card Game," its card names, text and art belong to Bandai. This repo ships **code and card IDs only**. In issues, please don't post:

- scraped or compiled card data
- card images or scans
- decklists that include card text (a list of card IDs such as `OP01-001` is fine)
- copies of Bandai's rule documents (link to them instead)

Refer to cards by ID and name. Quoting the single ability line a report is about is fine, but no more than that.

## Building and testing it yourself

**Prerequisites:** Java 21+ and Maven 3.8+.

```bash
git clone https://github.com/Son9502/optcg.git
cd optcg
mvn test
```

The game runs without card data (it uses synthetic decks). The [README](README.md#quick-start) explains how to fetch and compile card data locally, the [card pipeline doc](documentation/card-pipeline.md) explains each step, and [ARCHITECTURE.md](ARCHITECTURE.md) explains how the parts fit together.

## Code of conduct

Be kind and assume good faith. Harassment or personal attacks aren't tolerated, and the maintainer may remove comments, close issues or block accounts to keep things civil. Everyone taking part agrees to the [Code of Conduct](CODE_OF_CONDUCT.md), which also explains how to report a problem.
