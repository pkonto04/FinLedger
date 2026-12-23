-- V9: economic terms per fund investment (management fee and carried interest)

CREATE TABLE investment_fee_terms (
                                      investment_id                BIGINT PRIMARY KEY REFERENCES fund_investments (id),
                                      fee_start_date               DATE          NOT NULL,
                                      investment_period_end        DATE          NOT NULL,
                                      investment_period_rate       NUMERIC(9, 6) NOT NULL CHECK (investment_period_rate BETWEEN 0 AND 1),
                                      post_investment_period_rate  NUMERIC(9, 6) NOT NULL CHECK (post_investment_period_rate BETWEEN 0 AND 1),
                                      hurdle_rate                  NUMERIC(9, 6) NOT NULL CHECK (hurdle_rate BETWEEN 0 AND 1),
                                      carry_rate                   NUMERIC(9, 6) NOT NULL CHECK (carry_rate BETWEEN 0 AND 1),
                                      catch_up_rate                NUMERIC(9, 6) NOT NULL CHECK (catch_up_rate BETWEEN 0 AND 1),
                                      updated_at                   TIMESTAMP(6)  NOT NULL,
                                      CONSTRAINT chk_fee_terms_dates CHECK (investment_period_end >= fee_start_date)
);