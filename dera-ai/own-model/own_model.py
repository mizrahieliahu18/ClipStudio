"""Dera AI: original random-init decoder, synthetic grounding experiment only."""
import argparse
import itertools
import json
import random
import time
import torch
from torch import nn

NAMES = ('ana', 'luis', 'eva', 'leo', 'mia', 'noe', 'lia', 'sam')
COLORS = ('rojo', 'azul', 'verde', 'negro', 'blanco', 'gris', 'rosa', 'morado')
VOCAB = ('<pad>', 'tiene', '.', 'color', '?') + NAMES + COLORS
IDS = {word: i for i, word in enumerate(VOCAB)}

class Decoder(nn.Module):
    def __init__(self):
        super().__init__()
        self.token = nn.Embedding(len(VOCAB), 64)
        self.position = nn.Embedding(32, 64)
        self.blocks = nn.ModuleList([nn.TransformerEncoderLayer(64, 4, 128,
            dropout=0.0, activation='gelu', batch_first=True, norm_first=True)
            for _ in range(2)])
        self.norm = nn.LayerNorm(64)
        self.head = nn.Linear(64, len(VOCAB), bias=False)
        self.head.weight = self.token.weight

    def forward(self, ids):
        n = ids.shape[1]
        x = self.token(ids) + self.position(torch.arange(n, device=ids.device))
        mask = torch.ones(n, n, device=ids.device, dtype=torch.bool).triu(1)
        for block in self.blocks:
            x = block(x, src_mask=mask, is_causal=True)
        return self.head(self.norm(x))


def data(seed):
    # Split unordered associations before creating any permutations or queries.
    # No identical three-fact set can occur in both training and test.
    groups = list(itertools.product(itertools.combinations(NAMES, 3),
                                    itertools.permutations(COLORS, 3)))
    rng = random.Random(seed)
    rng.shuffle(groups)
    def encode(group):
        names, colors = group
        facts = list(zip(names, colors))
        rng.shuffle(facts)
        query, answer = rng.choice(facts)
        words = [w for name, color in facts for w in (name, 'tiene', color, '.')]
        words += ['color', query, '?']
        return [IDS[w] for w in words], IDS[answer]
    def tensorize(groups):
        x, y = zip(*(encode(g) for g in groups))
        return torch.tensor(x), torch.tensor(y)
    return tensorize(groups[:10000]), tensorize(groups[10000:11000]), tensorize(groups[11000:12000])


def score(model, split):
    x, y = split
    model.eval()
    with torch.no_grad():
        logits = torch.cat([model(batch)[:, -1] for batch in x.split(128)])
        return {'exact': int((logits.argmax(-1) == y).sum()), 'total': len(y),
                'loss': round(nn.functional.cross_entropy(logits, y).item(), 5)}


def main():
    p = argparse.ArgumentParser()
    p.add_argument('--steps', type=int, default=1200)
    p.add_argument('--seed', type=int, default=42)
    p.add_argument('--output', default='dera_weights.pt')
    args = p.parse_args()
    torch.set_num_threads(2)
    torch.manual_seed(args.seed)
    train, validation, test = data(args.seed)
    model = Decoder()
    before = score(model, validation)
    opt = torch.optim.AdamW(model.parameters(), lr=0.002)
    start = time.monotonic()
    for step in range(args.steps):
        model.train()
        idx = torch.randint(len(train[1]), (64,))
        loss = nn.functional.cross_entropy(model(train[0][idx])[:, -1], train[1][idx])
        opt.zero_grad(set_to_none=True)
        loss.backward()
        nn.utils.clip_grad_norm_(model.parameters(), 1.0)
        opt.step()
    after = score(model, validation)
    held_out = score(model, test)
    torch.save({'weights': model.state_dict(), 'optimizer': opt.state_dict(), 'vocab': VOCAB, 'steps': args.steps, 'seed': args.seed, 'rng': torch.get_rng_state()}, args.output)
    print(json.dumps({'experiment': 'synthetic source fact retrieval, NOT general language intelligence',
        'initialization': 'random, no pretrained weights', 'seed': args.seed,
        'parameters': sum(p.numel() for p in model.parameters()), 'steps': args.steps,
        'train_examples': len(train[1]), 'test_disjoint_fact_sets': len(test[1]),
        'validation_before': before, 'validation_after': after, 'held_out_after': held_out, 'seconds': round(time.monotonic()-start, 3),
        'torch': torch.__version__, 'device': 'CPU'}, indent=2))

if __name__ == '__main__':
    main()
