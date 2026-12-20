// Goug Labs | MIT | 0.1.0
library(name: "SampleLibrary", namespace: "gouglabs", author: "John Goughenour",
        description: "Shared text helpers", category: "utility")
String gougCleanText(String value) { value?.trim() ?: "" }
