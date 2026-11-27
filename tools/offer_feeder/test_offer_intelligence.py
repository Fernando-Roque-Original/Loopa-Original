import time
import unittest

from offer_intelligence import parse_shopee_ids, rank_and_select_offers, score_offer_complex


class OfferIntelligenceTests(unittest.TestCase):
    def test_rejects_out_of_stock_zero_commission_and_stale(self):
        now = 1_800_000_000.0
        zero_stock = {
            "shop_id": "111111",
            "item_id": "222222",
            "produto": "Fritadeira Elétrica Air Fryer 4L",
            "preco": 189.0,
            "comissao": 10.0,
            "nota": 4.9,
            "vendas": 800,
            "estoque": 0,
            "atualizado_em": now - 3600,
        }
        ev_stock = score_offer_complex(zero_stock, now=now)
        self.assertFalse(ev_stock["eligible"])
        self.assertEqual(ev_stock["reject_reason"], "zero_stock")

        stale = dict(zero_stock, estoque=25, atualizado_em=now - 72 * 3600)
        ev_stale = score_offer_complex(stale, now=now, max_stale_hours=48.0)
        self.assertFalse(ev_stale["eligible"])
        self.assertIn("stale_offer", ev_stale["reject_reason"])

        zero_comm = dict(zero_stock, estoque=25, comissao=0.0)
        ev_comm = score_offer_complex(zero_comm, now=now)
        self.assertFalse(ev_comm["eligible"])
        self.assertEqual(ev_comm["reject_reason"], "zero_commission")

    def test_ranks_fresh_high_demand_and_diversifies_subcategories(self):
        now = time.time()
        candidates = [
            {
                "url": "https://shopee.com.br/product/10001/20001",
                "produto": "Organizador Giratório Cozinha Acrílico 360",
                "preco": 64.9,
                "comissao": 11.0,
                "nota": 4.9,
                "vendas": 3200,
                "atualizado_em": now - 1800,
            },
            {
                "url": "https://shopee.com.br/product/10002/20002",
                "produto": "Pote Organizador Hermético Kit 6 Peças",
                "preco": 69.9,
                "comissao": 10.5,
                "nota": 4.8,
                "vendas": 2900,
                "atualizado_em": now - 1800,
            },
            {
                "url": "https://shopee.com.br/product/10003/20003",
                "produto": "Mini Processador Elétrico Portátil USB",
                "preco": 49.9,
                "comissao": 12.0,
                "nota": 4.9,
                "vendas": 2600,
                "atualizado_em": now - 1800,
            },
            {
                "url": "https://shopee.com.br/product/10004/20004",
                "produto": "Item Indisponível Sem Estoque",
                "preco": 55.0,
                "comissao": 10.0,
                "nota": 4.8,
                "vendas": 500,
                "atualizado_em": now - 1800,
            },
        ]
        selected, rejected = rank_and_select_offers(candidates, limit=3, now=now)
        self.assertEqual(len(selected), 3)
        self.assertEqual(len(rejected), 1)
        self.assertEqual(parse_shopee_ids(candidates[0]), ("10001", "20001"))
        # Diversidade evita duas subcategorias idênticas em #1 e #2
        self.assertNotEqual(selected[0]["evaluation"]["subcategory"], selected[1]["evaluation"]["subcategory"])


if __name__ == "__main__":
    unittest.main()
