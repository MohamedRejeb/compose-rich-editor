// Browser test timeouts. The seeded fuzz suites (RichTextEditCorruptionFuzzTest,
// RichTextHtmlRoundTripFuzzTest, Issue716StringIndexFuzzTest, RichTextJsonRoundTripFuzzTest)
// run hundreds of scenarios inside a single test method, so they block the page for a long
// time on a slow CI runner. Two things then end the run:
//
// - mocha's 2s default per test, which fails with a bare "Error" and no message.
// - karma losing contact with the page, because a blocked page cannot answer its pings
//   ("Disconnected ... ping timeout") or report progress ("no message in 30000 ms").
//
// A page that really hangs still fails, after five minutes.
config.set({
    client: {
        mocha: {
            timeout: 120000
        }
    },
    pingTimeout: 300000,
    browserNoActivityTimeout: 300000,
    browserDisconnectTimeout: 60000
});
