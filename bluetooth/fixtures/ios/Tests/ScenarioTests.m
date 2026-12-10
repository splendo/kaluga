/*
 Copyright 2026 Splendo Consulting B.V. The Netherlands

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.

 */

#import <BluetoothFixtures/BluetoothFixtures.h>
#import <CoreBluetooth/CoreBluetooth.h>
#import <XCTest/XCTest.h>
#import <objc/runtime.h>

static NSDictionary<NSString *, NSArray<BluetoothFixturesHostTest *> *> *testsByClass;

/** The superclass of the test classes ScenarioRegistrar creates, each with the tests of one class of the module's tests. */
@interface ScenarioTestCase : XCTestCase
@end

@interface BluetoothAuthorization : NSObject <CBCentralManagerDelegate>
@end

@implementation BluetoothAuthorization

- (void)centralManagerDidUpdateState:(CBCentralManager *)central {
}

// A fresh install asks once, keyed to the bundle id; the scenarios only check the answer.
+ (void)await {
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        if (CBManager.authorization != CBManagerAuthorizationNotDetermined) return;
        printf("Bluetooth: answer the prompt of %s on this device to let the scenarios use Bluetooth\n", NSProcessInfo.processInfo.processName.UTF8String);
        BluetoothAuthorization *delegate = [BluetoothAuthorization new];
        CBCentralManager *manager = [[CBCentralManager alloc] initWithDelegate:delegate queue:nil];
        NSDate *deadline = [NSDate dateWithTimeIntervalSinceNow:120];
        while (CBManager.authorization == CBManagerAuthorizationNotDetermined && deadline.timeIntervalSinceNow > 0) {
            [NSRunLoop.mainRunLoop runUntilDate:[NSDate dateWithTimeIntervalSinceNow:0.5]];
        }
        (void)manager;
    });
    if (CBManager.authorization != CBManagerAuthorizationAllowedAlways) {
        printf("Bluetooth: %s is not allowed to use Bluetooth (authorization %ld); allow it in the privacy settings of this device\n",
               NSProcessInfo.processInfo.processName.UTF8String, (long)CBManager.authorization);
    }
}

@end

@implementation ScenarioTestCase

+ (XCTestSuite *)defaultTestSuite {
    XCTestSuite *suite = [XCTestSuite testSuiteWithName:NSStringFromClass(self)];
    for (BluetoothFixturesHostTest *test in testsByClass[NSStringFromClass(self)]) {
        [suite addTest:[self testCaseWithSelector:NSSelectorFromString(test.name)]];
    }
    return suite;
}

+ (void)setUp {
    [super setUp];
    [BluetoothAuthorization await];
}

@end

static void RunHostTest(XCTestCase *testCase, BluetoothFixturesHostTest *test) {
    XCTestExpectation *done = [testCase expectationWithDescription:test.description];
    __block BluetoothFixturesHostTestResult *result;
    // A test blocks its thread for as long as it runs, and CoreBluetooth needs the main run loop, which XCTest runs while
    // it waits.
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        result = [test run];
        [done fulfill];
    });
    [testCase waitForExpectations:@[ done ] timeout:test.timeoutSeconds ? test.timeoutSeconds.doubleValue : 24 * 60 * 60];
    if (result.skipped) XCTSkip(@"%@", result.skipped);
    if (result.failure) XCTFail(@"%@", result.failure);
}

/**
 * The test bundle's principal class, which XCTest creates before it looks for tests: it creates a test class for each
 * class of the tests that the filter in the environment selects, with a method for each test.
 */
@interface ScenarioRegistrar : NSObject
@end

@implementation ScenarioRegistrar

- (instancetype)init {
    self = [super init];
    BluetoothFixturesXCTestHost *host = BluetoothFixturesXCTestHost.shared;
    NSString *filter = NSProcessInfo.processInfo.environment[host.FILTER_VARIABLE];
    NSMutableDictionary<NSString *, NSMutableArray<BluetoothFixturesHostTest *> *> *tests = [NSMutableDictionary dictionary];
    for (BluetoothFixturesHostTest *test in [host testsFilter:filter]) {
        if (!tests[test.className]) tests[test.className] = [NSMutableArray array];
        [tests[test.className] addObject:test];
    }
    testsByClass = tests;
    [tests enumerateKeysAndObjectsUsingBlock:^(NSString *className, NSArray<BluetoothFixturesHostTest *> *classTests, BOOL *stop) {
        Class testClass = objc_allocateClassPair(ScenarioTestCase.class, className.UTF8String, 0);
        for (BluetoothFixturesHostTest *test in classTests) {
            IMP run = imp_implementationWithBlock(^(XCTestCase *testCase) { RunHostTest(testCase, test); });
            class_addMethod(testClass, NSSelectorFromString(test.name), run, "v@:");
        }
        objc_registerClassPair(testClass);
    }];
    return self;
}

@end
