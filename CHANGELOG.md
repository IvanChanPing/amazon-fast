# Changelog

## 0.6.0 (2026-12-30)
- Store pages of brands in our own screen, laid out like in Amazon's app: wide picture, white bar with menu, search and share that stays at the top, big picture tiles, videos, product cards with colour dots and Add to cart, Home / For You where Amazon has it.
- The brand name on a product page can be tapped: "Visit the X Store" opens the store, "Brand: X" the list of that brand.
- Best Sellers and New Releases open in our own screen too, with all departments in the menu.
- Share on the product page and in stores.
- Going back from a product, the results stay where they were (since 0.5.1 they jumped to the top). A list opened from a product no longer replaces the list below it.

## 0.5.2 (2026-12-30)
- The big photo of every result is fetched ahead. A tapped photo flies into the product page as the big one, and no second, larger copy fades in over it any more.
- Photos in lists, in the cart and in rows of other products have the same shape as on the product page.
- Barcode: the scanner did not start ("This phone has no barcode scanner"), because a part of Google's library was missing from the finished app.
- Home no longer shows a red failure for a moment when Amazon puts a page in between.

## 0.5.1 (2026-12-30)
- A filter now visibly rolls up when it is closed; before, it faded out so fast that it seemed to vanish. Going from one filter to another, the panel glides to its new height.
- The same for everything else that opens and closes downwards, such as the categories in the Menu.
- All filters: the strip with the yellow button stays until the page has slid away behind it.
- Results open at the very top; the first product was partly cut off.

## 0.5.0 (2026-12-30)
- Search with a photo, from the phone's pictures or the camera: Amazon's own photo search marks what it sees, one tap shows the products that look like it. Barcodes can be scanned too.
- Menu like in Amazon's app: shortcuts, coloured tiles, and categories that open one at a time, with all of the website's departments.
- Filters like in Amazon's app: one filter unrolls under its button, all filters open as a page with names at the left and choices at the right. The page stays open while choosing.
- No back arrow on Home, You, Cart and Menu any more.
- Product page: the bar with Top, Details, Explore and Reviews looks like in Amazon's app now (grey Top cell, orange line).
- "No results" is said as such and no longer shown as a failure.
- "All departments" led to a page Amazon has removed; gone.

## 0.4.1 (2026-12-30)
- Home: the page is seen all round the search field, as in Amazon's app; a thin veil while scrolling down, the shop buttons slip behind the field.
- After Back the search field is empty again.
- Small lying pictures on Home are no longer blown up.
- Product page: Amazon's Choice, colour photos, price under each size, videos in our own player, and the category path.
- A price per piece is no longer shown as an old price.

## 0.4.0 (2026-12-30)
- New look, after Amazon's own app: wooden bar with the round search field, bottom bar with Home, You, Cart and Menu, its colours, sizes and (if its app is on the phone) its fonts.
- Home page with Amazon's big pictures and cards; the bar takes the colour of the picture and gets pale while scrolling.
- Suggestions with small pictures while typing, earlier searches, and speaking instead of typing.
- Filter buttons above the results, and clothes two in a row like in Amazon's app.
- Photos open full screen, with small photos below, pinch and double tap.
- Everything moves softly: the tapped photo flies into the product page, parts open and close, the arrow turns, the tabs slide through the page, numbers roll, buttons give way.
- Add to Cart takes the place of the bottom bar while scrolling down, as in Amazon's app.
- Reviews: Amazon shows single reviews only after signing in; the app now says so and has the sign-in button right there. After signing in the page loads again with them.
- Reviews look like in Amazon's app: verified purchase, photos, Read more.
- Ads no longer stand among the product details.
- Less hitching while a product is still arriving.

## 0.3.0 (2026-12-30)
- Product page has everything under the buy button: details, specifications, description, other products and reviews, in the order of Amazon's app.
- A bar to jump to Details, Explore and Reviews, and Add to cart fixed at the bottom.
- Sizes and colours can be chosen (they were empty).
- Opening a product no longer redraws the page: photo and title stay, new things appear below.
- The very first search no longer fails when Amazon checks the browser first: the app asks once more by itself.
- Closing Amazon's check shows a red failure instead of "Loading..." forever.
- Asks the phone for its fastest screen rate.

## 0.2.0 (2026-12-30)
- First version with live Amazon data: search, product, cart, quantity, delete, sizes and colours.
- Sign-in, checkout and orders open Amazon's own page inside the app.
- Every failure is a big red box with the exact reason, "Try again" and "Go on with Amazon's page".
- Amazon's page after a failure carries a red bar saying so; a product tapped there opens in our own screen.
- Pasting an Amazon link or a B0... product number opens that product.
- Logs upload by themselves, without search words or account data.
