# Prices are stored with a valid-from date from version 1

Version 1 shows only the current price, but every price is stored as its own row with a valid-from date instead of one price field on the Sub. The price history screen and the savings figure in the archive come later; storing prices this way now avoids a data migration then and keeps the past costs that those features need.
