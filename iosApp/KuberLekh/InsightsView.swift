import SwiftUI
import Charts
import KuberLekhCore

/// Any month vs the one before: 6-month trend, spending pace, day by day, where it went (donut +
/// groups → categories → entries), biggest spends, top payees, how you paid, money in.
struct InsightsView: View {
    @EnvironmentObject private var model: AppModel
    @State private var year: Int32 = 0
    @State private var month: Int32 = 0
    @State private var r: UiInsights?
    // What's open (closed again when the month changes).
    @State private var openGroup: String?
    @State private var openLine: String?
    @State private var openDay: Int32?

    private var loadKey: String { "\(year)-\(month)-\(model.version)" }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                TipCard(.insights)
                if let r { content(r) } else { ProgressView().frame(maxWidth: .infinity) }
            }
            .padding(16)
        }
        .pageBackground()
        .navigationTitle("Insights")
        .toolbar { monthSwitcher }
        .navigationDestination(for: String.self) { DetailView(id: $0) }
        .task(id: loadKey) { await load() }
    }

    private func load() async {
        if year == 0 {
            let key = await model.read { $0.currentMonthKey(nowMillis: AppModel.now) } ?? ""
            let parts = key.split(separator: "-").compactMap { Int32($0) }
            guard parts.count == 2 else { return }
            year = parts[0]; month = parts[1]
            return // the change of year/month reloads
        }
        let y = year, m = month
        r = await model.read { $0.insights(year: y, month: m, nowMillis: AppModel.now) }
    }

    private func shift(_ by: Int32) {
        let idx = year * 12 + (month - 1) + by
        year = idx / 12
        month = idx % 12 + 1
        openGroup = nil; openLine = nil; openDay = nil
    }

    private func pickMonth(_ y: Int32, _ m: Int32) {
        year = y; month = m
        openGroup = nil; openLine = nil; openDay = nil
    }

    @ToolbarContentBuilder private var monthSwitcher: some ToolbarContent {
        ToolbarItemGroup(placement: .topBarTrailing) {
            Button { shift(-1) } label: { Image(systemName: "chevron.left") }
                .accessibilityLabel("Previous month")
            Text(r?.label ?? "").font(.subheadline.weight(.semibold))
            Button { shift(1) } label: { Image(systemName: "chevron.right") }
                .disabled(!(r?.canGoNext ?? false))
                .accessibilityLabel("Next month")
        }
    }

    @ViewBuilder private func content(_ r: UiInsights) -> some View {
        summary(r)
        TrendCard(bars: r.trend) { y, m in pickMonth(y, m) }
        if r.showPace {
            PaceCard(r: r)
            DayByDayCard(r: r, selected: $openDay)
        }
        WhereItWentCard(r: r, openGroup: $openGroup, openLine: $openLine)
        if !r.biggest.isEmpty { biggest(r) }
        if !r.payees.isEmpty { payees(r) }
        if !r.modes.isEmpty { modes(r) }
        if !r.moneyIn.isEmpty { moneyIn(r) }
        SmallHint(text: "Only spends count. Refunds from shops reduce spending. Money received, transfers between your accounts, investments and card bill payments are never counted.")
    }

    private func summary(_ r: UiInsights) -> some View {
        Card {
            Text(r.spentLabel).font(.subheadline).foregroundStyle(.secondary)
            Text(r.total).font(.system(size: 36, weight: .heavy)).minimumScaleFactor(0.6).lineLimit(1)
            ChangeChip(text: r.changeText, good: r.changeGood)
            Text(r.summary).font(.footnote).foregroundStyle(.secondary)
        }
    }

    private func biggest(_ r: UiInsights) -> some View {
        Card {
            CardTitle(text: "Biggest spends")
            ForEach(r.biggest, id: \.id) { t in EntryLink(row: t) }
            if let note = r.biggestNote { SmallHint(text: note) }
        }
    }

    private func payees(_ r: UiInsights) -> some View {
        Card {
            CardTitle(text: "Top payees")
            ForEach(r.payees, id: \.key) { line in
                OpenableLine(line: line, open: $openLine, tone: .primary, showBar: false)
            }
            SmallHint(text: "Tap a payee to see each payment.")
        }
    }

    private func modes(_ r: UiInsights) -> some View {
        Card {
            CardTitle(text: "How you paid")
            ForEach(r.modes, id: \.key) { m in
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(m.name + " · " + m.detail).font(.subheadline)
                        Spacer()
                        Text(m.total).font(.subheadline.weight(.semibold))
                    }
                    Bar(fraction: m.fraction, color: Theme.accent)
                }
            }
        }
    }

    /// Money in: separate from spending, never subtracted from it.
    private func moneyIn(_ r: UiInsights) -> some View {
        Card {
            HStack {
                CardTitle(text: "Money in")
                Spacer()
                Text(r.moneyInTotal).font(.subheadline.weight(.bold)).foregroundStyle(Theme.good)
            }
            SmallHint(text: "Not counted in spending. Total leaves out your own accounts and card bill payments.")
            ForEach(r.moneyIn, id: \.key) { line in
                OpenableLine(line: line, open: $openLine, tone: Theme.good, showBar: true)
            }
            SmallHint(text: "Tap a line to see each entry; \"Not sorted yet\" ones can be sorted from their details.")
        }
    }
}

// MARK: - Cards

struct TrendCard: View {
    let bars: [UiMonthBar]
    let pick: (Int32, Int32) -> Void

    var body: some View {
        Card {
            CardTitle(text: "Last 6 months")
            HStack(alignment: .bottom, spacing: 8) {
                ForEach(bars, id: \.label) { b in bar(b) }
            }
            .frame(height: 130)
            .accessibilityElement(children: .contain)
        }
    }

    private func bar(_ b: UiMonthBar) -> some View {
        Button { pick(b.year, b.month) } label: {
            VStack(spacing: 4) {
                Spacer(minLength: 0)
                Text(b.value).font(.caption2).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.7)
                UnevenRoundedRectangle(topLeadingRadius: 4, topTrailingRadius: 4)
                    .fill(Theme.accent.opacity(b.selected ? 1 : 0.3))
                    .frame(height: max(3, 80 * b.fraction))
                Text(b.label).font(.caption2.weight(b.selected ? .bold : .regular))
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(b.label) \(b.value)")
    }
}

/// Running total through the month: this month (solid) against the month before (dashed).
struct PaceCard: View {
    let r: UiInsights

    private struct Point: Identifiable {
        let id: String
        let day: Int
        let value: Double
        let series: String
    }

    private var points: [Point] {
        let now = r.paceNow.enumerated().map { Point(id: "n\($0.offset)", day: $0.offset + 1, value: $0.element.doubleValue, series: "This month") }
        let before = r.paceBefore.enumerated().map { Point(id: "b\($0.offset)", day: $0.offset + 1, value: $0.element.doubleValue, series: "Last month") }
        return before + now
    }

    var body: some View {
        Card {
            CardTitle(text: "Spending pace")
            chart.frame(height: 140)
            Text(r.paceText).font(.footnote).foregroundStyle(r.paceBad ? Theme.bad : Theme.good)
            if let p = r.paceProjection { SmallHint(text: p) }
        }
    }

    private var chart: some View {
        Chart(points) { p in
            LineMark(x: .value("Day", p.day), y: .value("Spent", p.value))
                .foregroundStyle(by: .value("Month", p.series))
                .lineStyle(p.series == "This month" ? StrokeStyle(lineWidth: 2.5, lineCap: .round)
                                                     : StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
                .interpolationMethod(.monotone)
        }
        .chartForegroundStyleScale(["This month": Theme.accent, "Last month": Color.gray])
        .chartXScale(domain: 1...Int(r.paceDays))
        .chartYAxis(.hidden)
        .chartXAxis { AxisMarks(values: [1, 8, 15, 22, 29]) }
        .chartLegend(position: .bottom, alignment: .leading)
        .accessibilityLabel(r.paceText)
    }
}

/// One bar per day; tap a day to see what was spent on it.
struct DayByDayCard: View {
    let r: UiInsights
    @Binding var selected: Int32?

    var body: some View {
        Card {
            CardTitle(text: "Day by day")
            bars.frame(height: 110)
            HStack {
                ForEach([1, 8, 15, 22, 29].filter { $0 <= Int(r.daysInMonth) }, id: \.self) { d in
                    Text("\(d)").font(.caption2).foregroundStyle(.secondary).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            details
        }
    }

    private var bars: some View {
        HStack(alignment: .bottom, spacing: 2) {
            ForEach(0..<Int(r.daysInMonth), id: \.self) { i in
                if i < r.days.count { dayBar(r.days[i]) } else { futureBar }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Daily spending; tap a day for its entries")
    }

    private func dayBar(_ d: UiDayBar) -> some View {
        let on = selected == nil || selected == d.day
        let color: Color = d.hasSpend ? Theme.accent.opacity(on ? 1 : 0.3) : Theme.field
        return Button { selected = selected == d.day ? nil : d.day } label: {
            VStack(spacing: 0) {
                Spacer(minLength: 0)
                RoundedRectangle(cornerRadius: 2).fill(color).frame(height: max(3, 110 * d.fraction))
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(d.day) \(r.monthShort), \(d.total)")
    }

    private var futureBar: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 0)
            RoundedRectangle(cornerRadius: 2).fill(Theme.field).frame(height: 3)
        }
        .frame(maxWidth: .infinity)
    }

    @ViewBuilder private var details: some View {
        if let day = selected, Int(day) >= 1, Int(day) <= r.days.count {
            let d = r.days[Int(day) - 1]
            Text("\(d.day) \(r.monthShort): \(d.total)").font(.subheadline.weight(.semibold))
            if d.rows.isEmpty { SmallHint(text: "No spends this day.") }
            ForEach(d.rows, id: \.id) { t in EntryLink(row: t) }
        } else {
            Text(r.daySummary).font(.footnote).foregroundStyle(.secondary)
            SmallHint(text: "Tap a day to see its entries.")
        }
    }
}

/// Donut of spending by group, then the groups as bars; tap for the categories inside, then a
/// category for its entries. The list doubles as the donut's legend.
struct WhereItWentCard: View {
    let r: UiInsights
    @Binding var openGroup: String?
    @Binding var openLine: String?
    @State private var angle: Double?

    var body: some View {
        Card {
            CardTitle(text: "Where it went")
            if r.groups.isEmpty {
                Text("No spends this month.").foregroundStyle(.secondary)
            } else {
                donut.frame(height: 200)
                ForEach(r.groups, id: \.group) { g in groupRow(g) }
                SmallHint(text: "Tap a slice or a row for the categories inside, then a category to see its entries.")
            }
        }
    }

    private var selectedGroup: UiGroupLine? { r.groups.first { $0.group == openGroup } }

    private var donut: some View {
        Chart(r.groups, id: \.group) { g in
            SectorMark(angle: .value("Share", g.share), innerRadius: .ratio(0.62), angularInset: 1.5)
                .foregroundStyle(Theme.group(g.group))
                .opacity(openGroup == nil || openGroup == g.group ? 1 : 0.35)
        }
        .chartAngleSelection(value: $angle)
        .onChange(of: angle) { _, a in
            guard let a else { return }
            toggle(groupAt(a))
        }
        .chartBackground { _ in
            VStack(spacing: 2) {
                Text(selectedGroup?.name ?? "Spent").font(.caption).foregroundStyle(.secondary)
                Text(selectedGroup?.total ?? r.total).font(.headline)
                if let g = selectedGroup { Text("\(g.percent)%").font(.caption2).foregroundStyle(.secondary) }
            }
        }
        .accessibilityLabel("Spending by group")
    }

    /// The group under a tapped angle (angles run through the cumulative shares).
    private func groupAt(_ a: Double) -> String? {
        var sum = 0.0
        for g in r.groups {
            sum += g.share
            if a <= sum { return g.group }
        }
        return r.groups.last?.group
    }

    private func toggle(_ group: String?) {
        withAnimation { openGroup = openGroup == group ? nil : group }
    }

    private func groupRow(_ g: UiGroupLine) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Button { toggle(g.group) } label: {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 8) {
                        Dot(color: Theme.group(g.group))
                        Text(g.name + "  ·  \(g.percent)%").font(.subheadline)
                        Spacer()
                        Text(g.total).font(.subheadline.weight(.semibold))
                    }
                    Bar(fraction: g.fraction, color: Theme.group(g.group))
                    Text(g.changeText).font(.caption2).foregroundStyle(g.changeBad ? Theme.bad : Theme.good)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if openGroup == g.group {
                ForEach(g.categories, id: \.key) { c in
                    OpenableLine(line: c, open: $openLine, tone: .primary, showBar: false).padding(.leading, 18)
                }
            }
        }
    }
}

// MARK: - Small pieces

/// A line (category, payee, money-in kind) that opens to list its entries.
struct OpenableLine: View {
    let line: UiLine
    @Binding var open: String?
    let tone: Color
    let showBar: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button { withAnimation { open = open == line.key ? nil : line.key } } label: {
                HStack {
                    Text(line.name + "  ·  " + line.detail).font(.subheadline).lineLimit(1)
                    Spacer()
                    Text(line.total).font(.subheadline.weight(.semibold)).foregroundStyle(tone)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if showBar { Bar(fraction: line.fraction, color: tone) }
            if open == line.key {
                ForEach(line.rows, id: \.id) { t in EntryLink(row: t) }
            }
        }
    }
}

/// An entry that opens its transaction page.
struct EntryLink: View {
    let row: UiTxn
    var body: some View {
        NavigationLink(value: row.id) { TxnRow(row: row, subtitle: row.day + " · " + row.source) }
            .buttonStyle(.plain)
    }
}

struct Bar: View {
    let fraction: Double
    let color: Color
    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(Theme.field)
                Capsule().fill(color).frame(width: geo.size.width * min(1, max(0.02, fraction)))
            }
        }
        .frame(height: 8)
        .accessibilityHidden(true)
    }
}

struct ChangeChip: View {
    let text: String
    let good: Bool
    var body: some View {
        let color = good ? Theme.good : Theme.bad
        Text(text)
            .font(.caption.weight(.semibold))
            .foregroundStyle(color)
            .padding(.horizontal, 10).padding(.vertical, 3)
            .background(color.opacity(0.12), in: Capsule())
    }
}

struct SmallHint: View {
    let text: String
    var body: some View {
        Text(text).font(.caption2).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
    }
}
