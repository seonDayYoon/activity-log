package kr.cheheom.calendar;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;

public final class ParserCheck {
    public static void main(String[] args) throws Exception {
        LocalDate posted = LocalDate.of(2026, 11, 25);
        if (CampaignListener.sourceEnabled(Store.KAKAO) || !CampaignListener.sourceEnabled(Store.PACKAGES[0])) {
            throw new AssertionError("KakaoTalk intake must remain paused without disabling campaign app notifications");
        }
        if (!Store.supermembersDeadline(LocalDate.of(2026, 12, 29)).equals(LocalDate.of(2027, 1, 5))) {
            throw new AssertionError("Supermembers deadline must cross year boundaries");
        }
        java.time.LocalDateTime visit = BookingMessage.halfHour(java.time.LocalDateTime.of(2026, 12, 3, 19, 47));
        BookingMessage dinner = new BookingMessage(CampaignPlatform.DINNER, CampaignPlatform.DINNER.label, visit,
            2, "김하늘", "하늘로그");
        String booking = dinner.format("https://blog.naver.com/example", "");
        VisitParser.Result booked = VisitParser.parse(booking.replace("업체명: ", "업체명: 길동이네"), posted, true);
        if (!booking.contains("업체명: \n방문 일시 : 2026년 12월 3일 (목요일) / 오후 7시 30분\n방문인원 : 2명")
            || !LocalDate.of(2026, 12, 3).equals(booked.date) || !LocalTime.of(19, 30).equals(booked.time)
            || booked.platform != CampaignPlatform.DINNER || !"길동이네".equals(booked.title)
            || !booking.contains("김하늘(하늘로그)") || !booking.contains(BookingMessage.DEFAULT_INQUIRY)
            || !booking.endsWith("\n참고 URL: https://blog.naver.com/example")) {
            throw new AssertionError("Reservation copy template must round-trip through text import");
        }
        BookingMessage solo = new BookingMessage(CampaignPlatform.SUPERMEMBERS, CampaignPlatform.SUPERMEMBERS.label,
            visit.plusDays(1), 1, "김하늘", "하늘로그");
        String customInquiry = "해당 시간에 예약 부탁드립니다.";
        String editedBooking = dinner.format("", customInquiry).replace("업체명: ", "업체명: 길동이네");
        String updatedBooking = solo.updateDraft(editedBooking, dinner, customInquiry);
        if (!updatedBooking.startsWith("안녕하세요.\n슈퍼멤버스")
            || updatedBooking.contains("체험단에 선정된")
            || !updatedBooking.contains("(금요일) / 오후 7시 30분\n방문인원 : 1명")
            || !updatedBooking.contains("업체명: 길동이네")
            || !updatedBooking.endsWith(BookingMessage.SOLO_INQUIRY)
            || updatedBooking.contains("1인 방문도 가능한지")
            || !dinner.updateDraft(updatedBooking, solo, customInquiry).endsWith(customInquiry)) {
            throw new AssertionError("Reservation controls must preserve edits and apply the selected platform and party");
        }
        Store.Item deadlineOnly = new Store.Item();
        deadlineOnly.state = "saved";
        deadlineOnly.type = "리뷰 마감";
        deadlineOnly.date = posted.toString();
        Store.Item visitOnly = new Store.Item();
        visitOnly.state = "saved";
        visitOnly.type = "방문 예정";
        visitOnly.date = posted.toString();
        if (Store.countVisitsOn(java.util.List.of(deadlineOnly), posted) != 0
            || Store.countVisitsOn(java.util.List.of(visitOnly, deadlineOnly), posted) != 1) {
            throw new AssertionError("Tomorrow visit banner must exclude deadlines");
        }
        MembershipCapture membership = MembershipCapture.read("예약불필요 시간제한없음\n충남 홍성군\n오얏리라멘\n"
            + "50% 할인 최대 20,000원 할인 적용\n이용금액 40,000원까지 50% 적용\n금액 미리 계산하기\n"
            + "예약 여부 예약 불필요\n예약 안내 예약없이 방문 가능하나, 대기가 발생할 수\n있습니다.\n매장 소개\n다른 내용");
        if (!membership.region.equals("충남 홍성군") || !membership.business.equals("오얏리라멘")
            || membership.reservation != MembershipCapture.Reservation.NOT_REQUIRED
            || !membership.note.contains("최대 20,000원 할인 적용") || !membership.note.contains("40,000원")
            || !membership.note.contains("예약 안내 예약없이 방문") || membership.note.contains("다른 내용")) {
            throw new AssertionError("Membership screenshot extraction failed");
        }
        String station = "예약불필요 시간제한없음\n@ 신논현역\n여울 혼술바\n"
            + "100% 할인 최대 50,000원 할인 적용\n예약 여부\n예약 필요\n"
            + "예약 안내 전화 예약 후 방문해 주세요.\n매장 소개";
        Store.Item stationItem = Store.previewCapture(station, posted, true, CampaignPlatform.NONE);
        if (stationItem == null || !"신논현역".equals(stationItem.region) || !"여울 혼술바".equals(stationItem.title)
            || !CampaignPlatform.SUPERMEMBERS.name().equals(stationItem.platform)
            || stationItem.reservation != MembershipCapture.Reservation.REQUIRED
            || !stationItem.note.contains("50,000원") || !stationItem.note.contains("전화 예약")) {
            throw new AssertionError("Membership station and labeled reservation extraction failed");
        }
        check("11월 28일 오후 7시에 방문하겠습니다", posted, LocalDate.of(2026, 11, 28), LocalTime.of(19, 0));
        check("2026-11-28 19:30 방문하겠습니다", posted, LocalDate.of(2026, 11, 28), LocalTime.of(19, 30));
        check("12월 3일 오후 12시 반에 방문합니다", posted, LocalDate.of(2026, 12, 3), LocalTime.of(12, 30));
        check("1월 2일 방문합니다", posted, LocalDate.of(2027, 1, 2), null);
        check("11월 28일 7시에 방문합니다", posted, LocalDate.of(2026, 11, 28), null);
        check("내일 오후 7시에 방문하겠습니다", posted, null, LocalTime.of(19, 0));
        check("11/28 또는 11/29 방문 가능할까요?", posted, null, null);
        check("토요일이나 일요일 가능할까요?", posted, null, null);
        check("2027-02-30 방문하겠습니다", posted, null, null);
        check("업체명: 모모식당 연남점\n주소: 서울 마포구 동교로 210\n방문 일시: 11.28(토) 저녁 7시 30분\n리뷰 마감: 12/03 오후 6시",
            posted, LocalDate.of(2026, 11, 28), LocalTime.of(19, 30), "서울 마포구 동교로 210", "모모식당 연남점");
        check("모모식당 연남점에 28일 저녁 7시 반에 방문하겠습니다", posted,
            LocalDate.of(2026, 11, 28), LocalTime.of(19, 30), "모모식당 연남점", "모모식당 연남점");
        check("11월 28일(금) 오후 7시에 방문하겠습니다", posted, null, LocalTime.of(19, 0));
        check("예약 일시: 11/28 00:30\n서울 마포구 동교로 210\n연락처: 010-1234-5678", posted,
            LocalDate.of(2026, 11, 28), LocalTime.of(0, 30), "서울 마포구 동교로 210", "");
        check("방문일: 11/28\n방문시간: 오후 7시\n장소: 010-1234-5678", posted,
            LocalDate.of(2026, 11, 28), LocalTime.of(19, 0));
        check("날짜: 20261128 시간: 오후 7시 매장: 모모식당 주소: 서울 마포구 동교로 210",
            posted, LocalDate.of(2026, 11, 28), LocalTime.of(19, 0), "서울 마포구 동교로 210", "모모식당");
        check("11월 28일 오후 7시에 모모식당에 방문할게요",
            posted, LocalDate.of(2026, 11, 28), LocalTime.of(19, 0), "모모식당", "모모식당");
        check("업체: 모모식당\n일시: 11/28 19:00", posted,
            LocalDate.of(2026, 11, 28), LocalTime.of(19, 0), "모모식당", "모모식당");
        check("장소: 모모식당\n예약 일정: 11/28 19:00", posted,
            LocalDate.of(2026, 11, 28), LocalTime.of(19, 0), "모모식당", "모모식당");
        check("안녕하세요!\\n디너의 여왕 그레이보컬스튜디오 체험단에 선정된 [이름]이라고 합니다!\\n\\n혹시 다음주 수요일 18일 오후 3시 예약 가능 할까요??",
            LocalDate.of(2026, 11, 26), LocalDate.of(2026, 12, 2), LocalTime.of(15, 0), "그레이보컬스튜디오", "그레이보컬스튜디오");
        check("디너의여왕 모모식당 체험단입니다. 혹시 11월 28일 오후 3시 예약 가능할까요?",
            posted, LocalDate.of(2026, 11, 28), LocalTime.of(15, 0), "모모식당", "모모식당");
        check("다음 주 월요일 오전 10시 방문", LocalDate.of(2026, 11, 29),
            LocalDate.of(2026, 11, 30), LocalTime.of(10, 0));
        check("11월 18일 오후 3시 방문", LocalDate.of(2026, 11, 26),
            LocalDate.of(2026, 11, 18), LocalTime.of(15, 0));
        VisitParser.Result platform = VisitParser.parse("강남맛집 모모식당 체험단입니다.", posted, true);
        if (platform.platform != CampaignPlatform.GANGNAM) throw new AssertionError("Missing platform");
        for (boolean sent : new boolean[] {true, false}) {
            if (VisitParser.parse("[레·뷰]에서 선정됐습니다", posted, sent).platform != CampaignPlatform.REVU
                || VisitParser.parse("디너-의 여왕에서 연락드립니다", posted, sent).platform != CampaignPlatform.DINNER
                || VisitParser.parse("리 뷰_노트캠페인 안내", posted, sent).platform != CampaignPlatform.REVIEWNOTE
                || VisitParser.parse("[레뷰/리뷰노트] 비교", posted, sent).platform != CampaignPlatform.NONE
                || VisitParser.parse("프리뷰노트", posted, sent).platform != CampaignPlatform.NONE) {
                throw new AssertionError("Campaign platform detection failed");
            }
        }
        System.out.println("SMS and notification platform recognition checks passed");
        if (!CaptureText.append("업체명\n공통  줄\n일정", "공통 줄\n일정\n마감일").equals("업체명\n공통  줄\n일정\n마감일")
            || !CaptureText.append("업체명\n일정", "일정\n마감일").equals("업체명\n일정\n마감일")
            || !CaptureText.append("업체명\n일정", "일정 다른 문장").equals("업체명\n일정\n일정 다른 문장")
            || !CaptureText.append("업체명\n일정", "일정").equals("업체명\n일정")
            || !CaptureText.append("업체명", " ").equals("업체명")) {
            throw new AssertionError("Floating capture text merge failed");
        }
        System.out.println("Floating capture text merge checks passed");
        String rawReview = "[서울] (떴다 해물찜)! #★\n리뷰 기간 26.12.03 ~ 26.12.17.\n\"상품\", '안내' / 2-3";
        String cleanReview = CaptureText.forReview(rawReview);
        if (!cleanReview.equals("[서울] (떴다 해물찜)! \n리뷰 기간 26.12.03  26.12.17.\n\"상품\", '안내' / 2-3")
            || !CaptureText.withOriginalMarkers(rawReview, cleanReview).equals(rawReview)
            || !CaptureText.withOriginalMarkers(rawReview, cleanReview + "\n추가 내용").equals(rawReview + "\n추가 내용")) {
            throw new AssertionError("Capture review presentation failed");
        }
        if (!CaptureMetadata.offer("제공 서비스/물품\n온샘 체험 키트 1개\n리뷰 등록기간\n12.01 ~ 12.17",
                CampaignPlatform.REVIEWNOTE).equals("온샘 체험 키트 1개")
            || !CaptureMetadata.business("[재택] 온샘 코리아", "").equals("온샘 코리아")
            || !CaptureMetadata.business("［재 택］\n온샘 코리아", "").equals("온샘 코리아")
            || !CaptureMetadata.region("[재택] 온샘 코리아").isEmpty()) {
            throw new AssertionError("Reviewnote home campaign or offer detection failed");
        }
        String[][] offers = {
            {"제공 내역: 식사권 2인\n방문 및 예약\n예약 필수", "식사권 2인"},
            {"제공물품\n• 스테이크\n• 음료 2잔\n리뷰 등록기간\n12.01 ~ 12.17", "스테이크\n음료 2잔"},
            {"[제공사항] 상품 1개", "상품 1개"},
            {"[서울 서초] 테스트 식당\n코스요리 체험권 (2인 기준)\nBlog 방문형", "코스요리 체험권 (2인 기준)"},
            {"제공 내역에 대한 비용이 청구될 수 있습니다.", ""}
        };
        for (int index = 0; index < offers.length; index++) {
            String actual = CaptureMetadata.offer(offers[index][0],
                index == 3 ? CampaignPlatform.GANGNAM : CampaignPlatform.NONE);
            if (!actual.equals(offers[index][1])) throw new AssertionError("Offer case " + index + " failed: " + actual);
        }
        System.out.println("Capture offer extraction checks passed");
        check("디너의 여왕 피저스", posted, null, null, "피저스", "피저스");
        check("레뷰에서 길동이네청과 체험단에 당첨된 [이름]입니다. 11월 28일 오후 3시 방문 가능할까요?",
            posted, LocalDate.of(2026, 11, 28), LocalTime.of(15, 0), "길동이네청과", "길동이네청과");
        check("안녕하세요. 레뷰에서 길동이네청과 체험단에 당첨된 사람입니다!\n주소: 서울 마포구 동교로 210",
            posted, null, null, "서울 마포구 동교로 210", "길동이네청과");
        check("디너의여왕:피저스, 11/28 19:00 방문", posted,
            LocalDate.of(2026, 11, 28), LocalTime.of(19, 0), "피저스", "피저스");
        check("레뷰 체험단에 당첨됐습니다.", posted, null, null);
        System.out.println("28 parser checks passed");
        checkSaveRules();
        checkCaptureDeadlines(posted);
        checkVisitReminder();
        checkTomorrowBanner();
        checkDeadlineOnlyInbox();
        checkUpcomingDeadlineWindow();
        checkCompletionWorkbook();
        checkCaptureMetadata();
        checkFocusedCapture();
        checkReviewnoteCapture();
    }

    private static void checkReviewnoteCapture() {
        LocalDate reference = LocalDate.of(2026, 11, 26);
        LocalDate expected = LocalDate.of(2026, 12, 17);
        String capture = "리뷰 노트\n[경기/고양시] 모모식당\n블로그\n신청 기간 11/25 ~ 12/01\n"
            + "리뷰 작성 기간 12/03 ~\n12/17";
        if (!CaptureMetadata.business(capture, "").equals("모모식당")
            || CaptureMetadata.platform(capture, CampaignPlatform.NONE) != CampaignPlatform.REVIEWNOTE
            || !expected.equals(VisitParser.captureDeadline(capture, reference))
            || !expected.equals(VisitParser.captureDeadline("리뷰 등록 일정\n12/03\n~ 12/17", reference))
            || !expected.equals(VisitParser.captureDeadline("리 뷰 제 출 기한: 12/17", reference))
            || VisitParser.captureDeadline("체험 기간 12/03 ~ 12/17", reference) != null) {
            throw new AssertionError("Reviewnote capture parsing failed");
        }
        System.out.println("Reviewnote date labels, split ranges and region heading checks passed");
    }

    private static void checkFocusedCapture() {
        LocalDate reference = LocalDate.of(2026, 11, 26);
        String raw = "1:18 5G 78%\n[서울 관악] 우이락 신림점\n신청 기간 26.11.25 – 26.12.01"
            + "\n발표 날짜 26.12.02\n리뷰 기간 26.12.03 – 26.12.17\n일 월 화 수 목 금 토"
            + "\n6 7 8 9 10 11 12\n고객센터 PASS 리워드 마이페이지";
        String focused = CaptureText.focus(raw, java.util.List.of(
            new CaptureText.Line("1:18 5G 78%", 0.01f, 0.03f),
            new CaptureText.Line("고객센터 PASS 리워드 마이페이지", 0.94f, 0.97f)));
        if (focused.contains("1:18") || focused.contains("리워드") || focused.contains("6 7 8 9")
            || !LocalDate.of(2026, 12, 17).equals(VisitParser.captureDeadline(focused, reference))
            || !"우이락 신림점".equals(CaptureMetadata.business(focused, ""))) {
            throw new AssertionError("Focused OCR must remove screen chrome while preserving campaign fields");
        }
        CaptureOcr.Result original = new CaptureOcr.Result(focused, java.util.List.of());
        CaptureOcr.Result disputed = new CaptureOcr.Result(
            focused.replace("26.12.17", "26.12.18"), java.util.List.of());
        if (!CaptureOcr.compare(original, disputed, reference).disagreement) {
            throw new AssertionError("Disagreement about the deadline must be shown for review");
        }
        System.out.println("Focused OCR and conflicting candidate checks passed");
    }

    private static void checkCaptureMetadata() {
        String title = "[서울 관악] 우이락 신림점";
        String capture = title + "\nblog 맛집\n신청해주셔서 감사해요 :)\n일정담기\n리워드\n리뷰 기간 26.12.03-26.12.17";
        if (!CaptureMetadata.business(capture, "").equals("우이락 신림점")
            || CaptureMetadata.platform(capture, CampaignPlatform.NONE) != CampaignPlatform.DINNER
            || CaptureMetadata.channel(capture) != CaptureMetadata.Channel.BLOG
            || CaptureMetadata.channel("캠페인 채널: 클 립\n블로그 이용안내") != CaptureMetadata.Channel.CLIP
            || CaptureMetadata.channel("콘텐츠 유형: 인스타그램") != CaptureMetadata.Channel.REELS
            || CaptureMetadata.Channel.fromCode("INSTAGRAM") != CaptureMetadata.Channel.REELS
            || CaptureMetadata.channel("콘텐츠 유형: 인스타그램 릴스") != CaptureMetadata.Channel.REELS
            || CaptureMetadata.channel(" [서울 관악] [릴스]  우이락 신림점\n블로그 안내") != CaptureMetadata.Channel.REELS
            || !CaptureMetadata.business(" [서울 관악] [릴스]  우이락 신림점", "").equals("우이락 신림점")
            || !CaptureMetadata.business("［강릉］ 【릴 스】  모모식당", "").equals("모모식당")
            || !CaptureMetadata.business("[서울 관악] [릴스] 그로키 스테이크", "").equals("그로키 스테이크")
            || !CaptureMetadata.business("[서울 관악]\n[릴 스]\n그로키 스테이크", "").equals("그로키 스테이크")
            || !CaptureMetadata.business("[잠실] [인스타그램] 그로키 스테이크", "").equals("그로키 스테이크")
            || !CaptureMetadata.business("", "[릴스] 그로키 스테이크").equals("그로키 스테이크")
            || !CaptureMetadata.region("레뷰 안내 [서울 관악] [릴스] 그로키 스테이크").equals("서울 관악")
            || !CaptureMetadata.region("[릴스] 그로키 스테이크").isEmpty()
            || !CaptureMetadata.business(" [서울 관악]   우이락 신림점  ", "").equals("우이락 신림점")
            || !CaptureMetadata.business("［강릉］모모식당", "").equals("모모식당")
            || !CaptureMetadata.business(" [연남동]  모모식당", "").equals("모모식당")
            || CaptureMetadata.channel("[서울 관악] 우이락 신림점") != CaptureMetadata.Channel.NONE
            || CaptureMetadata.channel("블로그 / 클립") != CaptureMetadata.Channel.NONE
            || CaptureMetadata.channel("콘텐츠 유형: 블로그 ＋ 클립") != CaptureMetadata.Channel.BLOG_CLIP
            || CaptureMetadata.channel("캠페인 채널: YouTube") != CaptureMetadata.Channel.YOUTUBE
            || CaptureMetadata.Channel.fromCode("YOUTUBE") != CaptureMetadata.Channel.YOUTUBE
            || CaptureMetadata.platform("https://www.revu.net/campaign/", CampaignPlatform.NONE) != CampaignPlatform.REVU
            || CaptureMetadata.platform("reviewnote.co.kr\nrevu.net", CampaignPlatform.NONE) != CampaignPlatform.NONE) {
            throw new AssertionError("Capture title, platform or channel recognition failed");
        }
        System.out.println("Capture title, platform and channel checks passed");
    }

    private static void checkCompletionWorkbook() throws Exception {
        LocalDate due = LocalDate.of(2026, 12, 31);
        Completion row = new Completion("디너의여왕", "모모 & 식당", due, LocalDate.of(2027, 1, 1));
        java.time.YearMonth period = java.time.YearMonth.of(2027, 1);
        Completion delivery = new Completion("레뷰", "연말 배송", due, LocalDate.of(2027, 12, 31), 1, "DELIVERY");
        if (!Completion.inMonth(row.completedOn, java.time.YearMonth.of(2027, 1))
            || Completion.inMonth(row.completedOn, java.time.YearMonth.of(2026, 12))) {
            throw new AssertionError("The completion month must be based on completedOn");
        }
        if (!Completion.inPeriod(delivery.completedOn, period, true)
            || Completion.inPeriod(delivery.completedOn, period, false)
            || Completion.inPeriod(due, period, true)) throw new AssertionError("Annual report uses completion year");
        if (!java.util.Arrays.equals(Completion.countByMethod(java.util.List.of(row, delivery)),
            new String[]{"0", "0", "1", "0", "1"})) throw new AssertionError("Fulfillment summary counts");
        Store.Item item = new Store.Item();
        item.deadline = due.toString();
        if (!Store.activeDeadline(item).equals(due.toString())) throw new AssertionError("Missing active deadline");
        item.completedDeadlines.add(due.toString());
        if (!Store.isCompleted(item) || !Store.activeDeadline(item).isEmpty()) {
            throw new AssertionError("Completed campaign must not remain active");
        }
        item.state = "saved";
        item.date = "2026-12-20";
        item.time = "14:00";
        if (VisitReminder.visitTime(item) != -1) throw new AssertionError("Completed campaign should have no visit reminder");
        Store.Item next = new Store.Item();
        next.date = item.date;
        next.time = item.time;
        if (Store.overlapsVisit(next, item, null)) throw new AssertionError("Completed campaign does not occupy a visit slot");
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        CompletionWorkbook.write(output, period, true, java.util.List.of(row, delivery));
        boolean found = false;
        boolean styled = false;
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(
            new java.io.ByteArrayInputStream(output.toByteArray()))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("xl/styles.xml".equals(entry.getName())) {
                    styled = new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).contains("FF4F6655");
                    continue;
                }
                if (!"xl/worksheets/sheet1.xml".equals(entry.getName())) continue;
                byte[] xml = zip.readAllBytes();
                org.w3c.dom.Document sheet = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder().parse(new java.io.ByteArrayInputStream(xml));
                org.w3c.dom.NodeList cells = sheet.getElementsByTagName("t");
                found = cells.item(0).getTextContent().equals("2027년 체험단 완료 내역")
                    && cells.item(15).getTextContent().equals("모모 & 식당")
                    && cells.item(16).getTextContent().equals("2026-12-31")
                    && cells.item(17).getTextContent().equals("2027-01-01")
                    && sheet.getElementsByTagName("v").item(5).getTextContent().equals("1")
                    && sheet.getElementsByTagName("autoFilter").item(0).getAttributes()
                        .getNamedItem("ref").getNodeValue().equals("A6:F8");
            }
        }
        if (!found || !styled) throw new AssertionError("Workbook content, styles, or XML escaping is incorrect");
        System.out.println("Completion periods, fulfillment summary, and Excel export checks passed");
    }

    private static void checkUpcomingDeadlineWindow() {
        LocalDate today = LocalDate.of(2026, 12, 30);
        if (Store.isUpcomingDeadline(today, today)
            || !Store.isUpcomingDeadline(today, today.plusDays(1))
            || !Store.isUpcomingDeadline(today, LocalDate.of(2027, 1, 2))
            || Store.isUpcomingDeadline(today, LocalDate.of(2027, 1, 3))
            || Store.isUpcomingDeadline(today, today.minusDays(1))) {
            throw new AssertionError("Deadline banners should show D-1 through D-3 across month boundaries");
        }
        System.out.println("Upcoming deadline window checks passed");
    }

    private static void checkDeadlineOnlyInbox() {
        Store.Item item = new Store.Item();
        item.type = "리뷰 마감";
        item.date = "2026-12-04";
        if (Store.needsVisitDate(item)) throw new AssertionError("Draft is handled separately");
        item.state = "saved";
        if (!Store.needsVisitDate(item)) throw new AssertionError("Saved deadline is missing a visit date");
        for (Store.Fulfillment mode : Store.Fulfillment.values()) {
            item.fulfillment = mode;
            if (Store.needsVisitDate(item) != mode.hasVisit() || !item.date.equals(Store.activeDeadline(item))) {
                throw new AssertionError("Saved deadline routing for " + mode);
            }
        }
        item.fulfillment = Store.Fulfillment.VISIT;
        Store.Item supermembers = new Store.Item();
        supermembers.state = "saved";
        supermembers.type = "리뷰 마감";
        supermembers.platform = CampaignPlatform.SUPERMEMBERS.name();
        if (!Store.needsVisitDate(supermembers) || !Store.activeDeadline(supermembers).isEmpty()) {
            throw new AssertionError("Dateless Supermembers must remain in inbox");
        }
        item.deadline = item.date;
        item.date = "2026-12-03";
        item.type = "방문 예정";
        if (Store.needsVisitDate(item)) throw new AssertionError("Visit date completes the schedule");
        Store.Item captured = new Store.Item();
        captured.type = "리뷰 마감";
        captured.source = "캡처 분석";
        if (!Store.needsInbox(captured)
            || !"마감, 방문 예정일이 필요합니다".equals(Store.captureDateNotice(captured))) {
            throw new AssertionError("Capture without dates needs a combined notice");
        }
        captured.state = "saved";
        captured.noDeadline = true;
        if (!Store.needsInbox(captured) || !"방문 예정일이 필요합니다".equals(Store.captureDateNotice(captured))
            || !Store.activeDeadline(captured).isEmpty()) {
            throw new AssertionError("Explicit absence of a deadline must keep an undated visit visible");
        }
        captured.fulfillment = Store.Fulfillment.DELIVERY;
        if (!Store.needsInbox(captured) || !Store.captureDateNotice(captured).isEmpty()) {
            throw new AssertionError("Dateless delivery remains visible without a visit notice");
        }
        System.out.println("Deadline-only inbox checks passed");
    }

    private static void checkTomorrowBanner() {
        LocalDate today = LocalDate.of(2026, 12, 31);
        long now = today.atTime(23, 45).atZone(VisitParser.SEOUL).toInstant().toEpochMilli();
        long end = Store.tomorrowSnoozeEnd(now);
        Store.Item first = new Store.Item();
        first.state = "saved";
        first.date = today.plusDays(1).toString();
        Store.Item second = new Store.Item();
        second.state = "saved";
        second.date = today.plusDays(2).toString();
        java.util.List<Store.Item> visits = java.util.List.of(first, second);
        LocalDate nextDay = today.plusDays(1);
        if (end != now + 86_400_000L
            || Store.tomorrowBannerCount(visits, today, now, 0) != 1
            || Store.tomorrowBannerCount(visits, today, now, end) != 0
            || Store.tomorrowBannerCount(visits, nextDay, end - 1, end) != 0
            || Store.tomorrowBannerCount(visits, nextDay, end, end) != 1
            || Store.tomorrowBannerCount(java.util.List.of(first), nextDay, end, end) != 0) {
            throw new AssertionError("Tomorrow banner must stay hidden for exactly 24 hours across midnight");
        }
        second.visitCompleted = true;
        if (Store.tomorrowBannerCount(visits, nextDay, end + 1, end) != 0) {
            throw new AssertionError("Completed visits must not trigger the banner");
        }
        System.out.println("Tomorrow banner 24-hour snooze and year rollover checks passed");
    }

    private static void checkVisitReminder() {
        Store.Item item = new Store.Item();
        item.date = "2026-12-04";
        item.time = "15:00";
        long visit = java.time.Instant.parse("2026-12-04T06:00:00Z").toEpochMilli();
        long hour = 3_600_000;
        if (VisitReminder.reminderTime(item, visit - 2 * hour) != -1) throw new AssertionError("Draft reminder");
        item.state = "saved";
        if (VisitReminder.reminderTime(item, visit - 2 * hour) != visit - hour
            || VisitReminder.reminderTime(item, visit - hour + 1) != -1) {
            throw new AssertionError("Expected reminder one hour before the Seoul visit time");
        }
        item.type = "리뷰 마감";
        if (VisitReminder.reminderTime(item, visit - 2 * hour) != -1) throw new AssertionError("Deadline reminder");
        item.type = "방문 예정";
        item.time = "";
        if (VisitReminder.reminderTime(item, visit - 2 * hour) != -1) throw new AssertionError("Date-only reminder");
        System.out.println("Visit reminder timing checks passed");
    }

    private static void checkCaptureDeadlines(LocalDate posted) {
        LocalDate expected = LocalDate.of(2026, 12, 4);
        if (!expected.equals(VisitParser.captureDeadline("업체명: 모모식당\n신청 마감: 11/27\n리뷰 마감: 12/04", posted))
            || !expected.equals(VisitParser.captureDeadline("리뷰 제출 기한\n2026.12.04", posted))
            || VisitParser.captureDeadline("방문일: 11/30\n신청 마감: 12/04", posted) != null
            || !expected.equals(VisitParser.captureDeadline("리뷰 등록 기간: 12/01~12/04", posted))
            || VisitParser.captureDeadline("리뷰 마감: 12/04\n캠페인 마감: 12/05", posted) != null) {
            throw new AssertionError("Screenshot deadline extraction");
        }
        if (!expected.equals(VisitParser.captureDeadline("리뷰기간: 12/01~12/04", posted))
            || !expected.equals(VisitParser.captureDeadline("콘텐츠 등록기간: 2026-12-01 - 2026-12-04", posted))
            || !expected.equals(VisitParser.captureDeadline("체험기기간\n12.01. ~ 12.04.", posted))
            || !expected.equals(VisitParser.captureDeadline("리뷰기간: 12/01-12/04", posted))
            || !LocalDate.of(2027, 1, 4).equals(VisitParser.captureDeadline("체험기 기간: 2026-12-28 ~ 01/04", posted))
            || VisitParser.captureDeadline("신청 기간: 12/01 ~ 12/04", posted) != null
            || VisitParser.captureDeadline("콘텐츠 등록기간: 2026-12-05 - 2026-12-04", posted) != null
            || VisitParser.captureDeadline("리뷰기간: 12/01 ~", posted) != null) {
            throw new AssertionError("Screenshot date range extraction");
        }
        if (!expected.equals(VisitParser.captureDeadline("리뷰 등록 12/01 ~ 12/04", posted))
            || !expected.equals(VisitParser.captureDeadline("리뷰등록\n26.12.01.(화) - 26.12.04.(금)", posted))
            || !expected.equals(VisitParser.captureDeadline("리뷰 등록: 12월 4일까지", posted))
            || VisitParser.captureDeadline("리뷰 등록: 12/01 ~", posted) != null) {
            throw new AssertionError("Review registration label extraction");
        }
        if (!expected.equals(VisitParser.captureDeadline(
                "리뷰 등록: 12/03\n리뷰 기간: 12/01 ~ 12/04\n콘텐츠 등록기간: 12/02 - 12/05", posted))
            || !expected.equals(VisitParser.captureDeadline("리뷰 기간: 12/01 - 12/04\n리뷰 등록: 12/05", posted))
            || VisitParser.captureDeadline("리뷰 기간: 12/01 ~\n리뷰 등록: 12/05", posted) != null) {
            throw new AssertionError("Review period must take precedence");
        }
        String campaign = "[서울 관악] 우이락 신림점\n캠페인 플랫폼: 디너의여왕\n";
        for (String review : new String[]{
            "리뷰\n기간\n26.12.01 ~ 26.12.04",
            "리뷰 기간\n26.12.01.  26.12.04.",
            "리뷰 기간 26.12.01 − 26.12.04"
        }) {
            CaptureOcr.Result capture = new CaptureOcr.Result(campaign + review, java.util.List.of());
            String confirmed = CaptureText.withOriginalMarkers(capture.focused, CaptureText.forReview(capture.focused));
            Store.Item draft = Store.previewCapture(confirmed, posted, true, CampaignPlatform.DINNER);
            if (draft == null || !expected.toString().equals(draft.date)) {
                throw new AssertionError("Dinner Queen floating capture deadline: " + review);
            }
        }
        if (VisitParser.captureDeadline("리뷰 기간 12/01 12/04 12/05", posted) != null
            || VisitParser.captureDeadline("리뷰 기간 날짜 12/01 12/04 참고", posted) != null) {
            throw new AssertionError("Ambiguous date rows must not become deadlines");
        }
        System.out.println("25 screenshot deadline checks passed");
    }

    private static void checkSaveRules() {
        Store.Item first = new Store.Item();
        first.title = "첫 번째 업체";
        first.date = "2026-12-02";
        first.time = "15:00";
        first.fingerprint = "same-message";
        Store.Item second = new Store.Item();
        second.title = "다른 업체";
        second.date = first.date;
        second.time = first.time;
        second.fingerprint = first.fingerprint;
        if (!Store.matchesImport(second, first, true) || Store.overlapsVisit(second, first, null)) {
            throw new AssertionError("Pending drafts should be reused without blocking a slot");
        }
        first.state = "saved";
        if (Store.matchesImport(second, first, true) || !Store.matchesImport(second, first, false)) {
            throw new AssertionError("Saved messages should be reusable while automatic imports stay deduplicated");
        }
        if (!Store.overlapsVisit(second, first, null) || Store.overlapsVisit(first, first, null)) {
            throw new AssertionError("Same visit slot should be blocked across businesses, except when editing itself");
        }
        second.type = "리뷰 마감";
        if (Store.overlapsVisit(second, first, null)) throw new AssertionError("A deadline is not a visit");
        second.type = "예약 확정";
        second.time = "16:00";
        if (Store.overlapsVisit(second, first, null)) throw new AssertionError("Different time should remain available");
        second.time = "";
        if (Store.overlapsVisit(second, first, null)) throw new AssertionError("A date-only entry has no time conflict");
        java.time.Instant visitTime = java.time.Instant.parse("2026-12-02T06:00:00Z");
        if (!visitTime.equals(Store.visitCompletionTime(first))) {
            throw new AssertionError("Timed visits become eligible at their Seoul visit time");
        }
        first.time = "";
        if (!java.time.Instant.parse("2026-12-02T15:00:00Z").equals(Store.visitCompletionTime(first))) {
            throw new AssertionError("Date-only visits become eligible after the Seoul visit day");
        }
        first.time = "15:00";
        first.deadline = "2026-12-04";
        first.visitCompleted = true;
        second.time = first.time;
        if (Store.visitCompletionTime(first) != null || Store.overlapsVisit(second, first, null)
            || Store.countVisitsOn(java.util.List.of(first), LocalDate.parse(first.date)) != 0
            || VisitReminder.visitTime(first) != -1 || !first.deadline.equals(Store.activeDeadline(first))) {
            throw new AssertionError("Completed visits must release the slot and keep their campaign deadline");
        }
        System.out.println("Schedule conflict and message reuse checks passed");
    }

    private static void check(String input, LocalDate posted, LocalDate date, LocalTime time) {
        check(input, posted, date, time, "", "");
    }

    private static void check(String input, LocalDate posted, LocalDate date, LocalTime time,
                              String place, String title) {
        VisitParser.Result result = VisitParser.parse(input, posted, true);
        if (!Objects.equals(result.date, date) || !Objects.equals(result.time, time)
            || !result.place.equals(place) || !result.title.equals(title)) {
            throw new AssertionError(input + " => " + result.date + " " + result.time
                + " / " + result.place + " / " + result.title);
        }
    }
}
